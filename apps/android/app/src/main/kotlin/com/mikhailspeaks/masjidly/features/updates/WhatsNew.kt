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
                    title = "تصميم زجاجي",
                    description = "مظهر زجاجي جديد للأزرار وعلامات التبويب والنوافذ المنبثقة مع انتقالات أكثر سلاسة.",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "قائمة في الصفحة الرئيسية",
                    description = "المشاركة والمقارنة والإعدادات أصبحت في زر واحد.",
                    icon = WhatsNewIcon.GRID,
                ),
                WhatsNewItem(
                    title = "أزرار الإشعارات",
                    description = "أصبحت بلغتك وتفتح الشاشة المناسبة.",
                    icon = WhatsNewIcon.NOTIFICATION,
                ),
            )
            "ur" -> listOf(
                WhatsNewItem(
                    title = "شیشے جیسا ڈیزائن",
                    description = "بٹنوں، ٹیبز اور پاپ اپس کا نیا شیشے جیسا انداز، اور زیادہ ہموار منتقلی۔",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "ہوم پر مینو",
                    description = "شیئر، موازنہ اور سیٹنگز اب ایک بٹن میں ہیں۔",
                    icon = WhatsNewIcon.GRID,
                ),
                WhatsNewItem(
                    title = "نوٹیفکیشن کے بٹن",
                    description = "اب آپ کی زبان میں ہیں اور درست اسکرین کھولتے ہیں۔",
                    icon = WhatsNewIcon.NOTIFICATION,
                ),
            )
            // Android 14 and older report Indonesian as "in".
            "id", "in" -> listOf(
                WhatsNewItem(
                    title = "Desain kaca",
                    description = "Tampilan kaca baru pada tombol, tab, dan pop-up, dengan transisi yang lebih halus.",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "Menu di Beranda",
                    description = "Bagikan, Bandingkan, dan Pengaturan kini ada dalam satu tombol.",
                    icon = WhatsNewIcon.GRID,
                ),
                WhatsNewItem(
                    title = "Tombol notifikasi",
                    description = "Kini memakai bahasa Anda dan membuka layar yang tepat.",
                    icon = WhatsNewIcon.NOTIFICATION,
                ),
            )
            else -> listOf(
                WhatsNewItem(
                    title = "Glass Design",
                    description = "Buttons, tabs and pop-ups have a new glass look, with smoother transitions.",
                    icon = WhatsNewIcon.PALETTE,
                ),
                WhatsNewItem(
                    title = "Home Menu",
                    description = "Share, Compare and Settings are now in one button.",
                    icon = WhatsNewIcon.GRID,
                ),
                WhatsNewItem(
                    title = "Notification Buttons",
                    description = "They now use your language and open the right screen.",
                    icon = WhatsNewIcon.NOTIFICATION,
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
                "id", "in" -> WhatsNewModalCopy(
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
