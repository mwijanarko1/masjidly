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
    COMPARE,
    GRID,
    HOURGLASS,
    LOCK,
    MAP,
    NOTIFICATION,
    PALETTE,
    REORDER,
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
                    title = "تحسينات واجهة المستخدم",
                    description = "تحسينات بسيطة في المظهر.",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "تنبيهات تغيّر الإقامة",
                    description = "تنبيه قبل يوم من تغيّر أوقات الإقامة في المسجد الذي اخترته.",
                    icon = WhatsNewIcon.NOTIFICATION,
                ),
                WhatsNewItem(
                    title = "تحديثات الجدول",
                    description = "شاهد الأوقات القديمة والجديدة في التطبيق بعد تحديث جدول المسجد.",
                    icon = WhatsNewIcon.TIMETABLE_UPDATE,
                ),
            )
            "ur" -> listOf(
                WhatsNewItem(
                    title = "یوزر انٹرفیس میں بہتری",
                    description = "ایپ کی ظاہری شکل میں معمولی بہتریاں۔",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "اقامت میں تبدیلی کے الرٹس",
                    description = "اپنی منتخب مسجد کے اوقاتِ اقامت بدلنے سے ایک دن پہلے اطلاع پائیں۔",
                    icon = WhatsNewIcon.NOTIFICATION,
                ),
                WhatsNewItem(
                    title = "ٹائم ٹیبل اپ ڈیٹس",
                    description = "ٹائم ٹیبل اپ ڈیٹ ہونے پر ایپ میں پرانے اور نئے اوقات دیکھیں۔",
                    icon = WhatsNewIcon.TIMETABLE_UPDATE,
                ),
            )
            "id" -> listOf(
                WhatsNewItem(
                    title = "Peningkatan tampilan",
                    description = "Perbaikan kecil pada tampilan.",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "Peringatan perubahan iqamah",
                    description = "Dapatkan notifikasi sehari sebelum waktu iqamah masjid pilihan Anda berubah.",
                    icon = WhatsNewIcon.NOTIFICATION,
                ),
                WhatsNewItem(
                    title = "Pembaruan jadwal",
                    description = "Lihat waktu lama dan baru di aplikasi setelah jadwal masjid diperbarui.",
                    icon = WhatsNewIcon.TIMETABLE_UPDATE,
                ),
            )
            else -> listOf(
                WhatsNewItem(
                    title = "UI Improvements",
                    description = "Small visual improvements.",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "Iqamah Change Alerts",
                    description = "Get notified the day before your selected masjid's iqamah times change.",
                    icon = WhatsNewIcon.NOTIFICATION,
                ),
                WhatsNewItem(
                    title = "Timetable Updates",
                    description = "See old and new times in the app after a timetable update.",
                    icon = WhatsNewIcon.TIMETABLE_UPDATE,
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
