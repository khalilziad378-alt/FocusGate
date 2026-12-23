package com.focusgate.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusStatsManagerInstrumentedTest {
    private lateinit var statsPreferences: SharedPreferences
    private lateinit var isolatedContext: Context

    @Before
    fun setUp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        statsPreferences = target.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE)
        statsPreferences.edit().clear().commit()
        isolatedContext = object : ContextWrapper(target) {
            override fun getApplicationContext(): Context = this

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                if (name == STATS_PREFS) statsPreferences else super.getSharedPreferences(name, mode)
        }
    }

    @After
    fun tearDown() {
        statsPreferences.edit().clear().commit()
    }

    @Test
    fun startPersistsMonotonicMetadataAndFinishRemovesItOnce() {
        FocusStatsManager.start(
            isolatedContext,
            startedAt = System.currentTimeMillis(),
            plannedMaximumMillis = 2 * 60_000L
        )

        assertTrue(statsPreferences.getLong(KEY_START_ELAPSED, 0L) > 0L)
        assertTrue(statsPreferences.contains(KEY_START_BOOT_COUNT))
        assertEquals(2 * 60_000L, statsPreferences.getLong(KEY_MAX_DURATION, 0L))

        FocusStatsManager.finish(isolatedContext, completed = false)

        assertFalse(statsPreferences.contains(KEY_START_AT))
        assertFalse(statsPreferences.contains(KEY_START_ELAPSED))
        assertFalse(statsPreferences.contains(KEY_START_BOOT_COUNT))
        assertFalse(statsPreferences.contains(KEY_MAX_DURATION))
        assertEquals(1, FocusStatsManager.read(isolatedContext).sessionsStarted)
        assertEquals(1, FocusStatsManager.read(isolatedContext).sessionsStoppedEarly)

        FocusStatsManager.finish(isolatedContext, completed = false)
        assertEquals(1, FocusStatsManager.read(isolatedContext).sessionsStoppedEarly)
    }

    private companion object {
        const val STATS_PREFS = "focusgate_settings"
        const val TEST_PREFS = "focus_stats_manager_instrumented_test"
        const val KEY_START_AT = "session_start_at"
        const val KEY_START_ELAPSED = "stats_session_start_elapsed_realtime"
        const val KEY_START_BOOT_COUNT = "stats_session_start_boot_count"
        const val KEY_MAX_DURATION = "stats_session_max_duration_ms"
    }
}
