package com.focusgate.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONArray
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class PendingScheduleReminderInstrumentedTest {
    private lateinit var testPreferences: SharedPreferences
    private lateinit var isolatedContext: Context

    @Before
    fun setUp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        testPreferences = target.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE)
        testPreferences.edit().clear().commit()
        isolatedContext = object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                if (name == STORE_PREFS) testPreferences else super.getSharedPreferences(name, mode)
        }
    }

    @After
    fun tearDown() {
        testPreferences.edit().clear().commit()
    }

    @Test
    fun missedReminderIsPersistedAndConsumedOnceWithProfileName() {
        val profile = JSONObject()
            .put("id", "profile-1")
            .put("name", "جلسة الكيمياء")
            .put("mode", "study")
            .put("durationMinutes", 25)
            .put("durationSeconds", 1_500)
            .put("allowedPackages", JSONArray())
            .put("blockedDomains", JSONArray())
            .put("pomodoroEnabled", false)
            .put("focusMinutes", 25)
            .put("breakMinutes", 5)
            .put("rounds", 4)
            .put("scheduleEnabled", true)
            .put("scheduleTimeMinutes", 600)
            .put("scheduleDaysMask", 1)
        testPreferences.edit()
            .putString("focus_profiles", JSONArray().put(profile).toString())
            .commit()

        FocusScheduleManager.recordMissedReminder(isolatedContext, "profile-1")
        FocusScheduleManager.recordMissedReminder(isolatedContext, "profile-1")

        assertEquals(
            listOf("جلسة الكيمياء"),
            FocusScheduleManager.consumeMissedReminderNames(isolatedContext)
        )
        assertTrue(FocusScheduleManager.consumeMissedReminderNames(isolatedContext).isEmpty())
    }

    @Test
    fun deletedProfileStillProducesGenericMissedReminder() {
        FocusScheduleManager.recordMissedReminder(isolatedContext, "deleted-profile")

        assertEquals(
            listOf("ملف محذوف أو غير متاح"),
            FocusScheduleManager.consumeMissedReminderNames(isolatedContext)
        )
    }

    private companion object {
        const val STORE_PREFS = "focusgate_settings"
        const val TEST_PREFS = "pending_schedule_reminder_instrumented_test"
    }
}
