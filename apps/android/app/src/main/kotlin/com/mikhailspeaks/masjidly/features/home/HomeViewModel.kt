package com.mikhailspeaks.masjidly.features.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.data.cache.PrayerTimesDiskCache
import com.mikhailspeaks.masjidly.features.compare.CompareDataStore
import com.mikhailspeaks.masjidly.domain.DailyIqamahTimes
import com.mikhailspeaks.masjidly.domain.DailyPrayerTimes
import com.mikhailspeaks.masjidly.domain.MonthName
import com.mikhailspeaks.masjidly.domain.MonthPrayerData
import com.mikhailspeaks.masjidly.domain.Mosque
import com.mikhailspeaks.masjidly.domain.MosqueSelection
import com.mikhailspeaks.masjidly.domain.NextPrayerCountdownResult
import com.mikhailspeaks.masjidly.domain.PrayerRepository
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import com.mikhailspeaks.masjidly.domain.RamadanPrayerData
import com.mikhailspeaks.masjidly.domain.TimetableChange
import com.mikhailspeaks.masjidly.domain.TimetableChangeDetector
import com.mikhailspeaks.masjidly.domain.TimetableChangeNotice
import com.mikhailspeaks.masjidly.domain.TimetableSeenState
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationScheduler
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import com.mikhailspeaks.masjidly.widget.WidgetPrayerSnapshotService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Android counterpart to iOS `HomeViewModel.swift` — same observable state fields and load flow.
 */
class HomeViewModel(
    private val repository: PrayerRepository,
    private val settings: SettingsStore,
    private val diskCache: PrayerTimesDiskCache,
    private val notificationScheduler: PrayerNotificationScheduler,
    private val widgetSnapshotService: WidgetPrayerSnapshotService,
) : ViewModel() {

    enum class LoadState {
        IDLE,
        LOADING,
        LOADED,
        EMPTY,
    }

    data class UiState(
        val loadState: LoadState = LoadState.IDLE,
        val mosques: List<Mosque> = emptyList(),
        val selectedMosque: Mosque? = null,
        val monthData: MonthPrayerData? = null,
        val ramadanData: RamadanPrayerData? = null,
        val displayedPrayerTimes: DailyPrayerTimes? = null,
        /** Masjid that [displayedPrayerTimes] belongs to. It lags [selectedMosque] while a new payload loads. */
        val timesMosqueId: String? = null,
        val iqamahTimes: DailyIqamahTimes? = null,
        val nextCountdown: NextPrayerCountdownResult? = null,
        val selectedPrayerIndex: Int = 0,
        /** Letter-picker index for the upcoming (or post-Isha) prayer when viewing today; null otherwise. */
        val currentPrayerIndex: Int? = null,
        val displayedDate: Instant = Instant.now(),
        val lastError: String? = null,
        val hasAvailablePrayerTimesFallback: Boolean = false,
        /** Unacknowledged timetable changes (today and later) for the mosque shown on Home. */
        val timetableChangeNotice: TimetableChangeNotice? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var loadedMonthNumber: Int? = null
    private var loadedMonthYear: Int? = null
    private var lastAvailablePrayerDate: Instant? = null
    private var refreshTask: Job? = null
    private var selectionJob: Job? = null

    /** Bumped on every selection change so a response for an earlier selection (A -> B -> A) is never published. */
    private var selectionGeneration = 0

    /** After a masjid switch, the next network-confirmed timetable becomes the baseline without a notice. */
    private var silentBaselineSlug: String? = null

    private fun defaultMosque(mosques: List<Mosque> = _uiState.value.mosques): Mosque? =
        MosqueSelection.resolveSelectedMosque(mosques, settings.selectedMosqueId, settings.selectedMosqueSlug)

    private fun displayedMosque(mosques: List<Mosque>): Mosque? =
        mosques.firstOrNull { it.id == settings.activeMosqueTabId && it.id in settings.openMosqueTabIds }
            ?: defaultMosque(mosques)

    /** A fresh Compare data store over the same repository and disk cache as Home. */
    fun makeCompareDataStore() = CompareDataStore(repository, diskCache)

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(loadState = LoadState.LOADING, lastError = null) }

            val cachedMosques = diskCache.loadMosques()
            if (cachedMosques != null) {
                val mosque = displayedMosque(cachedMosques)
                _uiState.update {
                    it.copy(mosques = cachedMosques, selectedMosque = mosque)
                }
                mosque?.let {
                    hydrateFromCache(it)
                    publishStoredTimetableNotice(it)
                }
            }

            runNetworkRefresh()
        }
    }

    fun manualRefresh() {
        val mosque = _uiState.value.selectedMosque ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(loadState = LoadState.LOADING) }
            try {
                refreshPrayerPayload(mosque)
                _uiState.update { it.copy(loadState = LoadState.LOADED, lastError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(loadState = LoadState.LOADED, lastError = e.localizedMessage)
                }
            }
        }
    }

    fun applySelectionFromSettings(tabSwitch: Boolean = false) {
        selectionJob?.cancel()
        selectionGeneration++
        selectionJob = viewModelScope.launch {
            val mosque = displayedMosque(_uiState.value.mosques) ?: return@launch
            val previousMosqueId = _uiState.value.selectedMosque?.id
            val switching = previousMosqueId != mosque.id
            if (switching) silentBaselineSlug = mosque.slug
            // Select + hydrate before clearing so cache hits never flash empty prayer content.
            _uiState.update {
                it.copy(
                    selectedMosque = mosque,
                    lastError = null,
                    timetableChangeNotice = if (switching) null else it.timetableChangeNotice,
                )
            }
            publishStoredTimetableNotice(mosque)
            val hasCachedTimes = hydrateFromCache(mosque)
            if (switching && !hasCachedTimes) {
                clearDisplayedPrayerTimes()
                _uiState.update { it.copy(monthData = null) }
            }
            if (previousMosqueId != null && previousMosqueId != mosque.id) {
                notificationScheduler.cancelIqamahChangeAlerts()
            }
            // Cached content stays visible while the selected mosque is revalidated.
            try {
                refreshPrayerPayload(mosque, updateWidget = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(lastError = e.localizedMessage) }
            }
            // Still the active/default mosque? (rapid tab switches cancel prior jobs)
            if (settings.activeMosqueTabId != mosque.id && settings.selectedMosqueId != mosque.id) {
                return@launch
            }
            // Widget first so a notification reschedule failure cannot block the home-screen chrome.
            refreshWidgetSnapshotForCurrentMosque()
            runCatching { resyncNotificationsIfNeeded() }
        }
    }

    /** Used by onboarding mosque selection — mirrors iOS `selectMosque`. */
    suspend fun switchToMosque(mosque: Mosque) {
        val switching = _uiState.value.selectedMosque?.id != mosque.id
        if (switching) silentBaselineSlug = mosque.slug
        _uiState.update {
            it.copy(
                selectedMosque = mosque,
                lastError = null,
                timetableChangeNotice = if (switching) null else it.timetableChangeNotice,
            )
        }
        publishStoredTimetableNotice(mosque)
        refreshPrayerPayload(mosque, updateWidget = false)
        refreshWidgetSnapshotForCurrentMosque()
        runCatching { resyncNotificationsIfNeeded() }
        _uiState.update { it.copy(loadState = LoadState.LOADED) }
    }

    fun setLastError(message: String?) {
        _uiState.update { it.copy(lastError = message) }
    }

    /** Called on resume. Revalidates the selected mosque; concurrent calls share one flight. */
    fun refreshFromNetworkIfStale() {
        if (_uiState.value.selectedMosque == null) return
        if (refreshTask?.isActive == true) return

        refreshTask = viewModelScope.launch {
            runNetworkRefresh()
        }
    }

    fun selectPrayerIndex(index: Int) {
        _uiState.update { it.copy(selectedPrayerIndex = index.coerceIn(0, 5)) }
    }

    fun goToPreviousDay() {
        // Match iOS `Calendar.current.date(byAdding: .day, …)` — local calendar day, not Sheffield.
        val zone = ZoneId.systemDefault()
        val newDate = ZonedDateTime.ofInstant(_uiState.value.displayedDate, zone)
            .minusDays(1)
            .toInstant()
        _uiState.update { it.copy(displayedDate = newDate) }
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    fun goToNextDay() {
        val zone = ZoneId.systemDefault()
        val newDate = ZonedDateTime.ofInstant(_uiState.value.displayedDate, zone)
            .plusDays(1)
            .toInstant()
        _uiState.update { it.copy(displayedDate = newDate) }
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    fun goToToday() {
        _uiState.update { it.copy(displayedDate = Instant.now()) }
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    /** Jump to a specific calendar day (e.g. from the native date picker). Mirrors iOS `goToDate`. */
    fun goToDate(date: Instant) {
        val parts = PrayerTimesEngine.getDateInSheffield(date)
        _uiState.update {
            it.copy(displayedDate = PrayerTimesEngine.sheffieldNoonUTC(parts.year, parts.month, parts.day))
        }
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    fun goToLastAvailablePrayerDate() {
        val last = lastAvailablePrayerDate ?: return
        _uiState.update { it.copy(displayedDate = last) }
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    suspend fun fetchMonthData(mosqueSlug: String, month: Int, year: Int): MonthPrayerData? {
        val monthName = MonthName.from(month) ?: return null
        return try {
            val data = repository.getMonthlyPrayerTimes(mosqueSlug, monthName, year)
            if (data != null && data.prayerTimes.isNotEmpty()) {
                diskCache.saveMonthly(mosqueSlug, monthName.rawValue, year, data)
                data
            } else {
                diskCache.removeMonthly(mosqueSlug, monthName.rawValue, year)
                data
            }
        } catch (_: Exception) {
            diskCache.loadMonthly(mosqueSlug, monthName.rawValue, year)
        }
    }

    private suspend fun runNetworkRefresh() {
        try {
            val cachedRevision = diskCache.loadDataRevision()
            val revision = runCatching { repository.getDataRevision() }.getOrNull()
            val cachedMosques = diskCache.loadMosques()
            val revisionUnchanged = revision != null && cachedRevision == revision && cachedMosques != null
            val list = if (revisionUnchanged) cachedMosques!! else repository.listMosques()
            val visible = MosqueSelection.visibleMosques(list)
            if (!revisionUnchanged) diskCache.saveMosques(visible)

            val mosque = displayedMosque(visible)
            if (mosque == null) {
                _uiState.update { it.copy(loadState = LoadState.EMPTY, mosques = visible) }
                return
            }

            // Only persist a resolved mosque once the user has finished onboarding.
            // Writing the default (MWHS) here blocked closest-mosque prefill.
            if (settings.hasCompletedOnboarding) {
                defaultMosque(visible)?.let { default ->
                    settings.selectedMosqueId = default.id
                    settings.selectedMosqueSlug = default.slug
                    settings.selectedCityGroupingKey = default.cityGroupingKey
                    settings.selectedCountryGroupingKey = MosqueSelection.countryGroupingKey(default)
                }
            }

            _uiState.update { it.copy(mosques = visible, selectedMosque = mosque) }
            publishStoredTimetableNotice(mosque)
            refreshPrayerPayload(mosque)
            if (revision != null) diskCache.saveDataRevision(revision)
            _uiState.update { it.copy(loadState = LoadState.LOADED, lastError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val mosques = _uiState.value.mosques
            _uiState.update {
                it.copy(
                    loadState = if (mosques.isEmpty()) LoadState.EMPTY else LoadState.LOADED,
                    lastError = e.localizedMessage,
                )
            }
        }
    }

    /** Mirrors iOS `refreshWidgetSnapshotForCurrentMosque` — always the settings default mosque. */
    suspend fun refreshWidgetSnapshotForCurrentMosque() {
        val mosque = defaultMosque() ?: return
        widgetSnapshotService.refreshSnapshot(mosque)
    }

    suspend fun resyncNotificationsIfNeeded() {
        try {
            resyncDailyNotifications()
        } finally {
            // Change alerts are independent of the daily toggles, so they must run even when the daily path throws.
            resyncIqamahChangeAlerts()
        }
    }

    private suspend fun resyncDailyNotifications() {
        val n = settings.notifications
        val mosque = defaultMosque()
        if (!n.masterEnabled || mosque == null) {
            notificationScheduler.cancelAllPrayerNotifications()
            return
        }
        notificationScheduler.rescheduleUpcomingPrayerNotifications(
            mosque = mosque,
            days = 7,
            settings = n,
            language = settings.appLanguage,
            asrIqamahPreference = settings.asrIqamahPreference,
        )
    }

    /** Day-before iqamah change alerts follow the masjid shown on Home and ignore the daily reminder toggles. */
    suspend fun resyncIqamahChangeAlerts() {
        // Before the mosque list loads there is no selection; keep existing alerts rather than cancelling them.
        val mosque = _uiState.value.selectedMosque ?: return
        runCatching {
            notificationScheduler.rescheduleIqamahChangeAlerts(
                mosque = mosque,
                language = settings.appLanguage,
                uses24Hour = settings.uses24HourTime,
                asrIqamahPreference = settings.asrIqamahPreference,
            )
        }.onFailure { if (it is CancellationException) throw it }
    }

    /**
     * Revalidates the displayed month against the server's per-mosque data versions.
     * Cached content stays visible until a newer payload replaces it.
     */
    private suspend fun refreshPrayerPayload(
        mosque: Mosque,
        updateWidget: Boolean = true,
    ) {
        val generation = selectionGeneration
        val sh = PrayerTimesEngine.getDateInSheffield(_uiState.value.displayedDate)
        val monthName = MonthName.from(sh.month) ?: return
        val isoDate = PrayerTimesEngine.isoDateString(sh.year, sh.month, sh.day)
        val cachedMonthly = diskCache.loadMonthly(mosque.slug, monthName.rawValue, sh.year)
        val cachedRamadan = diskCache.loadRamadan(mosque.slug, isoDate)
        val cachedVersions = diskCache.loadVersions(mosque.slug, monthName.rawValue, sh.year)

        fun isCurrent() = selectionGeneration == generation && _uiState.value.selectedMosque?.id == mosque.id
        fun showsRequestedMonth(): Boolean {
            val shown = PrayerTimesEngine.getDateInSheffield(_uiState.value.displayedDate)
            return shown.month == sh.month && shown.year == sh.year
        }

        suspend fun publish(monthly: MonthPrayerData?, ramadan: RamadanPrayerData?) {
            _uiState.update { it.copy(monthData = monthly, ramadanData = ramadan) }
            loadedMonthNumber = sh.month
            loadedMonthYear = sh.year
            reconcileTimetable(mosque, monthly, ramadan, sh.year, sh.month, TimetableSource.NETWORK)
            applyPrayerTimes(_uiState.value.displayedDate, mosque)
            if (updateWidget) {
                refreshWidgetSnapshotForCurrentMosque()
                runCatching { resyncNotificationsIfNeeded() }
            }
        }

        val versions = if (cachedMonthly != null) {
            try {
                repository.getPrayerDataVersions(mosque.slug, monthName, sh.year)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } else null
        if (versions != null && cachedVersions?.versions == versions && cachedMonthly != null) {
            if (!isCurrent()) return
            diskCache.saveVersions(mosque.slug, monthName.rawValue, sh.year, versions)
            if (!showsRequestedMonth()) return
            publish(cachedMonthly, cachedRamadan)
            return
        }

        // Parallel like iOS `async let`; sequential round trips made new tabs slow.
        val (monthly, ramadan) = try {
            coroutineScope {
                val monthly = async { repository.getMonthlyPrayerTimes(mosque.slug, monthName, sh.year) }
                val ramadan = async { repository.getRamadanTimetable(mosque.slug, isoDate) }
                monthly.await() to ramadan.await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isCurrent()) return
            throw e
        }

        if (!isCurrent()) return

        if (monthly != null && monthly.prayerTimes.isNotEmpty()) {
            diskCache.saveMonthly(mosque.slug, monthName.rawValue, sh.year, monthly)
        } else {
            diskCache.removeMonthly(mosque.slug, monthName.rawValue, sh.year)
        }
        ramadan?.let { diskCache.saveRamadan(mosque.slug, isoDate, it) }
        versions?.let { diskCache.saveVersions(mosque.slug, monthName.rawValue, sh.year, it) }

        if (!showsRequestedMonth()) return
        publish(monthly, ramadan)
    }

    private fun hydrateFromCache(mosque: Mosque): Boolean {
        val date = _uiState.value.displayedDate
        val sh = PrayerTimesEngine.getDateInSheffield(date)
        val monthName = MonthName.from(sh.month) ?: return false
        val isoDate = PrayerTimesEngine.isoDateString(sh.year, sh.month, sh.day)
        val monthly = diskCache.loadMonthly(mosque.slug, monthName.rawValue, sh.year) ?: return false
        val ramadan = diskCache.loadRamadan(mosque.slug, isoDate)

        _uiState.update {
            it.copy(
                selectedMosque = mosque,
                monthData = monthly,
                ramadanData = ramadan,
                loadState = LoadState.LOADED,
            )
        }
        loadedMonthNumber = sh.month
        loadedMonthYear = sh.year
        reconcileTimetable(mosque, monthly, ramadan, sh.year, sh.month, TimetableSource.CACHE)
        applyPrayerTimes(date, mosque)
        return _uiState.value.displayedPrayerTimes != null
    }

    private enum class TimetableSource {
        /** Disk cache that another consumer may have rewritten. Only seeds a missing baseline. */
        CACHE,

        /** Freshly fetched, or confirmed current by the server's per-mosque version. */
        NETWORK,
    }

    /**
     * Compares the timetable Home is about to show with the baseline Home last accepted, then moves the baseline forward.
     * The baseline lives in its own file because Compare and widgets rewrite the shared cache.
     */
    private fun reconcileTimetable(
        mosque: Mosque,
        monthly: MonthPrayerData?,
        ramadan: RamadanPrayerData?,
        year: Int,
        month: Int,
        source: TimetableSource,
    ) {
        val slug = mosque.slug
        val today = TimetableChangeDetector.todayIso(mosque.timezone)
        val original = diskCache.loadTimetableSeen(slug)
        val preference = settings.asrIqamahPreference
        var months = original?.months.orEmpty()
        var pending = original?.pending.orEmpty()
        if (original != null && original.asrPreference != preference.wireValue) {
            // Asr display depends on the preference; a preference change is not a timetable change.
            months = emptyMap()
        }

        val fresh = TimetableChangeDetector.snapshot(monthly, ramadan, year, month, slug, preference)
        val key = TimetableChangeDetector.monthKey(year, month, ramadan?.gregorianStart)
        if (fresh.isNotEmpty()) {
            val known = months[key]
            if (source == TimetableSource.NETWORK) {
                val silent = silentBaselineSlug == slug
                if (known != null) {
                    val pendingIds = pending.map { it.id }.toSet()
                    val found = TimetableChangeDetector.changes(known, fresh, today)
                        .filter { !silent || it.id in pendingIds }
                    if (found.isNotEmpty()) pending = TimetableChangeDetector.merge(pending, found, today)
                }
                months = months + (key to TimetableChangeDetector.upcoming(fresh, today))
                if (silent) silentBaselineSlug = null
            } else if (known == null) {
                months = months + (key to TimetableChangeDetector.upcoming(fresh, today))
            }
        }
        pending = pending.filter { it.date >= today }
        val currentMonthKey = today.take(7)
        months = months.filterKeys { it >= currentMonthKey }

        val state = TimetableSeenState(months = months, pending = pending, asrPreference = preference.wireValue)
        if (state != original) diskCache.saveTimetableSeen(slug, state)
        publishTimetableNotice(mosque, pending)
    }

    private fun publishStoredTimetableNotice(mosque: Mosque) {
        val today = TimetableChangeDetector.todayIso(mosque.timezone)
        val pending = diskCache.loadTimetableSeen(mosque.slug)?.pending.orEmpty().filter { it.date >= today }
        publishTimetableNotice(mosque, pending)
    }

    private fun publishTimetableNotice(mosque: Mosque, pending: List<TimetableChange>) {
        if (_uiState.value.selectedMosque?.slug != mosque.slug) return
        val notice = if (pending.isEmpty()) null else TimetableChangeNotice(mosque.slug, pending)
        if (_uiState.value.timetableChangeNotice != notice) {
            _uiState.update { it.copy(timetableChangeNotice = notice) }
        }
    }

    /** Dismisses the shown changes for good. Newer unseen changes, if any, stay pending. */
    fun acknowledgeTimetableChange() {
        val notice = _uiState.value.timetableChangeNotice ?: return
        val slug = notice.mosqueSlug
        val state = diskCache.loadTimetableSeen(slug) ?: TimetableSeenState()
        val remaining = state.pending - notice.changes.toSet()
        diskCache.saveTimetableSeen(slug, state.copy(pending = remaining))
        val mosque = _uiState.value.selectedMosque
        if (mosque != null && mosque.slug == slug) {
            publishTimetableNotice(mosque, remaining)
        } else {
            _uiState.update { it.copy(timetableChangeNotice = null) }
        }
    }

    private fun loadOrApplyPrayerTimesForDisplayedDate() {
        val mosque = _uiState.value.selectedMosque ?: run {
            clearDisplayedPrayerTimes()
            return
        }
        val target = _uiState.value.displayedDate
        if (loadedMonthMatches(target)) {
            applyPrayerTimes(target, mosque)
            return
        }
        clearDisplayedPrayerTimes()
        viewModelScope.launch { loadPrayerPayloadForDate(target, mosque) }
    }

    private suspend fun loadPrayerPayloadForDate(date: Instant, mosque: Mosque) {
        val parts = PrayerTimesEngine.getDateInSheffield(date)
        val monthName = MonthName.from(parts.month) ?: return
        val isoDate = PrayerTimesEngine.isoDateString(parts.year, parts.month, parts.day)

        try {
            val (monthly, ramadan) = coroutineScope {
                val monthly = async { repository.getMonthlyPrayerTimes(mosque.slug, monthName, parts.year) }
                val ramadan = async { repository.getRamadanTimetable(mosque.slug, isoDate) }
                monthly.await() to ramadan.await()
            }

            if (monthly != null && monthly.prayerTimes.isNotEmpty()) {
                diskCache.saveMonthly(mosque.slug, monthName.rawValue, parts.year, monthly)
            } else {
                diskCache.removeMonthly(mosque.slug, monthName.rawValue, parts.year)
            }
            ramadan?.let { diskCache.saveRamadan(mosque.slug, isoDate, it) }

            val displayedParts = PrayerTimesEngine.getDateInSheffield(_uiState.value.displayedDate)
            if (_uiState.value.selectedMosque?.slug != mosque.slug) return
            if (displayedParts.month != parts.month || displayedParts.year != parts.year) return

            _uiState.update {
                it.copy(
                    monthData = monthly,
                    ramadanData = ramadan,
                )
            }
            loadedMonthNumber = parts.month
            loadedMonthYear = parts.year
            reconcileTimetable(mosque, monthly, ramadan, parts.year, parts.month, TimetableSource.NETWORK)
            applyPrayerTimes(_uiState.value.displayedDate, mosque)
        } catch (_: Exception) {
            if (_uiState.value.selectedMosque?.slug != mosque.slug) return
            val cached = diskCache.loadMonthly(mosque.slug, monthName.rawValue, parts.year)
            if (cached != null) {
                val cachedRamadan = diskCache.loadRamadan(mosque.slug, isoDate)
                _uiState.update {
                    it.copy(
                        monthData = cached,
                        ramadanData = cachedRamadan,
                    )
                }
                loadedMonthNumber = parts.month
                loadedMonthYear = parts.year
                reconcileTimetable(mosque, cached, cachedRamadan, parts.year, parts.month, TimetableSource.CACHE)
                applyPrayerTimes(_uiState.value.displayedDate, mosque)
            }
        }
    }

    private fun applyPrayerTimes(date: Instant, mosque: Mosque?) {
        val state = _uiState.value
        if (mosque == null || state.monthData == null || !loadedMonthMatches(date)) {
            clearDisplayedPrayerTimes()
            return
        }
        val monthly = state.monthData
        val displayed = try {
            PrayerTimesEngine.resolvePrayerTimes(
                on = date,
                monthly = monthly,
                ramadan = state.ramadanData,
                asrTimingPreference = settings.asrIqamahPreference,
            )
        } catch (_: Exception) {
            null
        }
        val iqamah = try {
            PrayerTimesEngine.resolveIqamahTimes(
                on = date,
                monthly = monthly,
                ramadan = state.ramadanData,
            )
        } catch (_: Exception) {
            null
        }

        if (displayed != null) {
            lastAvailablePrayerDate = date
        }

        val now = Instant.now()
        val isToday = isSameSheffieldDay(date, now)
        val countdownResolved: Boolean
        val countdown = if (isToday && displayed != null && iqamah != null) {
            countdownResolved = true
            PrayerTimesEngine.getNextPrayerAndCountdown(
                prayerTimes = displayed,
                iqamahTimes = iqamah,
                mosqueSlug = mosque.slug,
                now = now,
                asrIqamahPreference = settings.asrIqamahPreference,
                includeTomorrowFajr = false,
            )
        } else {
            countdownResolved = false
            null
        }

        val currentIndex = PrayerTimesEngine.homeCurrentPrayerIndex(
            nextName = countdown?.nextName,
            isToday = isToday,
            countdownResolved = countdownResolved,
        )

        _uiState.update {
            val previousCurrent = it.currentPrayerIndex
            it.copy(
                displayedPrayerTimes = displayed,
                timesMosqueId = mosque.id,
                iqamahTimes = iqamah,
                nextCountdown = countdown,
                hasAvailablePrayerTimesFallback = lastAvailablePrayerDate != null,
                currentPrayerIndex = currentIndex,
                selectedPrayerIndex = if (currentIndex != null && currentIndex != previousCurrent) {
                    currentIndex
                } else {
                    it.selectedPrayerIndex
                },
            )
        }
    }

    private fun clearDisplayedPrayerTimes() {
        _uiState.update {
            it.copy(
                displayedPrayerTimes = null,
                iqamahTimes = null,
                nextCountdown = null,
                currentPrayerIndex = null,
            )
        }
    }

    private fun loadedMonthMatches(date: Instant): Boolean {
        val parts = PrayerTimesEngine.getDateInSheffield(date)
        return loadedMonthNumber == parts.month && loadedMonthYear == parts.year
    }

    private fun isSameSheffieldDay(a: Instant, b: Instant): Boolean {
        val left = PrayerTimesEngine.getDateInSheffield(a)
        val right = PrayerTimesEngine.getDateInSheffield(b)
        return left.year == right.year && left.month == right.month && left.day == right.day
    }
}
