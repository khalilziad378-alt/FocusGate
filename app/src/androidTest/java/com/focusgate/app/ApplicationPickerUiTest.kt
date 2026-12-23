package com.focusgate.app

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApplicationPickerUiTest {
    @Test
    fun appSearchShowsEmptyResultAndCommitmentKeepsThreeSlots() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
        val oldMode = prefs.getString("focus_mode", "study")
        val oldBlockApps = prefs.getBoolean("block_apps_enabled", true)
        val oldPomodoro = prefs.getBoolean("pomodoro_enabled", false)
        val oldEndAt = prefs.getLong("session_end_at", 0L)
        prefs.edit()
            .putString("focus_mode", "determined")
            .putBoolean("block_apps_enabled", true)
            .remove("session_end_at")
            .commit()

        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        try {
            instrumentation.waitForIdleSync()
            val search = findEditText(activity.window.decorView, "ابحث عن تطبيق...")
            assertNotNull("Blocking mode should show the app search field", search)
            instrumentation.runOnMainSync {
                search!!.setText("FocusGateNoMatchingAppName_83X")
            }

            val deadline = android.os.SystemClock.uptimeMillis() + 8_000L
            var emptyState: TextView? = null
            while (emptyState == null && android.os.SystemClock.uptimeMillis() < deadline) {
                instrumentation.waitForIdleSync()
                emptyState = findText(activity.window.decorView, "لا توجد تطبيقات تطابق البحث.")
                if (emptyState == null) android.os.SystemClock.sleep(100L)
            }
            assertNotNull("A non-matching query should display the Arabic empty state", emptyState)

            val commitmentMode = findTextExact(activity.window.decorView, "الالتزام")
            assertNotNull("Commitment mode remains accessible from the mode selector", commitmentMode)
            instrumentation.runOnMainSync { commitmentMode!!.performClick() }
            instrumentation.waitForIdleSync()
            for (slot in 1..CommitmentAppSlots.SLOT_COUNT) {
                assertNotNull(
                    "Commitment application slot $slot should remain visible",
                    findText(activity.window.decorView, "الخانة $slot:")
                )
            }
        } finally {
            activity.finish()
            prefs.edit().apply {
                putString("focus_mode", oldMode)
                putBoolean("block_apps_enabled", oldBlockApps)
                putBoolean("pomodoro_enabled", oldPomodoro)
                if (oldEndAt > 0L) putLong("session_end_at", oldEndAt) else remove("session_end_at")
            }.commit()
            instrumentation.waitForIdleSync()
        }
    }

    private fun findEditText(root: View, hint: String): EditText? {
        if (root is EditText && root.hint?.toString() == hint) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findEditText(root.getChildAt(index), hint)?.let { return it }
            }
        }
        return null
    }

    private fun findText(root: View, expected: String): TextView? {
        if (root is TextView && root.text.toString().startsWith(expected)) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findText(root.getChildAt(index), expected)?.let { return it }
            }
        }
        return null
    }

    private fun findTextExact(root: View, expected: String): TextView? {
        if (root is TextView && root.text.toString() == expected) return root
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                findTextExact(root.getChildAt(index), expected)?.let { return it }
            }
        }
        return null
    }
}
