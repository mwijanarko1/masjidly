package com.mikhailspeaks.masjidly.features.updates

import com.mikhailspeaks.masjidly.BuildConfig
import com.mikhailspeaks.masjidly.domain.AppLanguage
import java.util.Locale

/** Mirrors iOS `WhatsNewItem`. */
data class WhatsNewItem(
    val title: String,
    val description: String,
    val icon: WhatsNewIcon,
)

enum class WhatsNewIcon {
    BUG_FIX,
    CALENDAR,
    COMPARE,
    GRID,
    HOURGLASS,
    LOCK,
    MAP,
    NOTIFICATION,
    PALETTE,
    REORDER,
    SHARE,
    TIMETABLE_UPDATE,
    WIDGET,
}

/** Mirrors iOS `WhatsNew.swift`. */
object WhatsNew {
    val currentVersion: String
        get() = BuildConfig.VERSION_NAME.substringBefore("-")

    val currentBuild: String
        get() = BuildConfig.VERSION_CODE.toString()

    val fullVersionString: String
        get() = "$currentVersion ($currentBuild)"

    fun localizedUpdates(language: AppLanguage): List<WhatsNewItem> =
        localizedUpdates(language.resolvedLocale())

    fun localizedUpdates(locale: Locale): List<WhatsNewItem> {
        val code = locale.language.lowercase()
        return when (code) {
            "ar" -> listOf(
                WhatsNewItem(
                    title = "مشاركة أوقات الصلاة",
                    description = "شارك صورة لأوقات الأذان والإقامة في اليوم المعروض مع أصدقائك وعائلتك.",
                    icon = WhatsNewIcon.SHARE,
                ),
                WhatsNewItem(
                    title = "التقويم الهجري",
                    description = "اختر من الإعدادات التقويم المدني أو أم القرى للتواريخ الهجرية.",
                    icon = WhatsNewIcon.CALENDAR,
                ),
                WhatsNewItem(
                    title = "إصلاح الأخطاء",
                    description = "إصلاحات وتحسينات طفيفة.",
                    icon = WhatsNewIcon.BUG_FIX,
                ),
            )
            "ur" -> listOf(
                WhatsNewItem(
                    title = "نماز کے اوقات شیئر کریں",
                    description = "دکھائے گئے دن کے اذان اور اقامت کے اوقات کی تصویر دوستوں اور اہل خانہ کے ساتھ شیئر کریں۔",
                    icon = WhatsNewIcon.SHARE,
                ),
                WhatsNewItem(
                    title = "ہجری کیلنڈر",
                    description = "ہجری تاریخوں کے لیے سیٹنگز میں سول یا ام القریٰ منتخب کریں۔",
                    icon = WhatsNewIcon.CALENDAR,
                ),
                WhatsNewItem(
                    title = "بگ فکسز",
                    description = "معمولی بگ فکسز اور بہتری۔",
                    icon = WhatsNewIcon.BUG_FIX,
                ),
            )
            "id" -> listOf(
                WhatsNewItem(
                    title = "Bagikan waktu salat",
                    description = "Bagikan gambar waktu azan dan iqamah pada hari yang ditampilkan kepada teman dan keluarga.",
                    icon = WhatsNewIcon.SHARE,
                ),
                WhatsNewItem(
                    title = "Kalender Hijriah",
                    description = "Pilih kalender Sipil atau Umm al-Qura untuk tanggal Hijriah di Pengaturan.",
                    icon = WhatsNewIcon.CALENDAR,
                ),
                WhatsNewItem(
                    title = "Perbaikan bug",
                    description = "Perbaikan bug dan peningkatan kecil.",
                    icon = WhatsNewIcon.BUG_FIX,
                ),
            )
            else -> listOf(
                WhatsNewItem(
                    title = "Share Prayer Times",
                    description = "Share an image of the displayed day's adhan and iqamah times with friends and family.",
                    icon = WhatsNewIcon.SHARE,
                ),
                WhatsNewItem(
                    title = "Hijri Calendar",
                    description = "Choose the Civil or Umm al-Qura calendar for Hijri dates in Settings.",
                    icon = WhatsNewIcon.CALENDAR,
                ),
                WhatsNewItem(
                    title = "Bug Fixes",
                    description = "Minor bug fixes and improvements.",
                    icon = WhatsNewIcon.BUG_FIX,
                ),
            )
        }
    }
}

/** Mirrors iOS `WhatsNewModalCopy`. */
data class WhatsNewModalCopy(
    val title: String,
    val versionPrefix: String,
    val continueLabel: String,
) {
    fun versionLabel(version: String): String = "$versionPrefix $version"

    companion object {
        fun forLanguage(language: AppLanguage): WhatsNewModalCopy =
            forLocale(language.resolvedLocale())

        fun forLocale(locale: Locale): WhatsNewModalCopy {
            val code = locale.language.lowercase()
            return when (code) {
                "ar" -> WhatsNewModalCopy(
                    title = "تحديث مسجدلي!",
                    versionPrefix = "الإصدار",
                    continueLabel = "متابعة",
                )
                "ur" -> WhatsNewModalCopy(
                    title = "مسجدلی اپ ڈیٹ!",
                    versionPrefix = "ورژن",
                    continueLabel = "جاری رکھیں",
                )
                "id" -> WhatsNewModalCopy(
                    title = "Pembaruan Masjidly!",
                    versionPrefix = "Versi",
                    continueLabel = "Lanjut",
                )
                else -> WhatsNewModalCopy(
                    title = "Masjidly Update!",
                    versionPrefix = "Version",
                    continueLabel = "Continue",
                )
            }
        }
    }
}
