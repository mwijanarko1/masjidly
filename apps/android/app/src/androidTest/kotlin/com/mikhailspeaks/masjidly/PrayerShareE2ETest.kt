package com.mikhailspeaks.masjidly

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.features.updates.WhatsNew
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrayerShareE2ETest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun homeShareOpensSystemChooser() {
        val context = instrumentation.targetContext
        val preferences = context.getSharedPreferences("masjidly_settings", Context.MODE_PRIVATE)
        val fixture = mapOf(
            "appLanguage" to AppLanguage.ENGLISH.wireValue,
            "lastSeenBuildVersion" to WhatsNew.fullVersionString,
            "hasCompletedOnboarding" to true,
            "hasCompletedPrayerFocusOnboarding" to true,
            "hasCompletedEnjoymentReviewFlow" to true,
            "hasDismissedExactAlarmPrompt" to true,
            "hideQiblaCompass" to true,
        )
        val original = preferences.all
        val setup = preferences.edit()
        fixture.forEach { (key, value) ->
            when (value) {
                is Boolean -> setup.putBoolean(key, value)
                is String -> setup.putString(key, value)
            }
        }
        assertTrue(setup.commit())
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        try {
            val settings = LocaleStrings.t("accessibility.settings", AppLanguage.ENGLISH)
            val homeReady = eventually { findByDescription(settings) != null }
            val activePackage = instrumentation.uiAutomation.rootInActiveWindow?.packageName
            assertTrue("Home Settings was not visible; active window: $activePackage", homeReady)
            val share = LocaleStrings.t("accessibility.share", AppLanguage.ENGLISH)
            assertTrue("Home is missing the prayer-times share button", eventually { findByDescription(share) != null })
            assertFalse(isChooserResumed())
            saveScreenshot("android-home.png")
            val button = generateSequence(findByDescription(share)) { it.parent }.firstOrNull { it.isClickable }
            assertTrue("Share button could not be tapped", button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
            assertTrue("The system chooser did not open", eventually { isChooserResumed() })
            saveScreenshot("android-share-sheet.png")
        } finally {
            instrumentation.runOnMainSync { activity.finishAndRemoveTask() }
            val restore = preferences.edit()
            fixture.keys.forEach { key ->
                when (val value = original[key]) {
                    is Boolean -> restore.putBoolean(key, value)
                    is String -> restore.putString(key, value)
                    null -> restore.remove(key)
                }
            }
            restore.commit()
        }
    }

    private fun saveScreenshot(name: String) {
        val arguments = InstrumentationRegistry.getArguments()
        if (arguments.getString("shareEvidence") != "true") return
        val outputDir = File(requireNotNull(arguments.getString("additionalTestOutputDir")))
        check(outputDir.isDirectory || outputDir.mkdirs())
        val automation = instrumentation.uiAutomation
        automation.waitForIdle(500, 5_000)
        val screenshot = requireNotNull(automation.takeScreenshot()) { "Could not capture $name" }
        try {
            File(outputDir, name).outputStream().use {
                assertTrue("Could not save $name", screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            screenshot.recycle()
        }
    }

    private fun findByDescription(label: String): AccessibilityNodeInfo? {
        fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isVisibleToUser && node.isEnabled && node.contentDescription?.toString() == label) {
                return node
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(::find)?.let { return it }
            }
            return null
        }
        return instrumentation.uiAutomation.rootInActiveWindow?.let(::find)
    }

    private fun isChooserResumed(): Boolean = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand("dumpsys activity activities"),
    ).bufferedReader().useLines { lines ->
        lines.any { "topResumedActivity=" in it && "ChooserActivity" in it }
    }

    private fun eventually(condition: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return true
            SystemClock.sleep(200)
        }
        return condition()
    }
}
