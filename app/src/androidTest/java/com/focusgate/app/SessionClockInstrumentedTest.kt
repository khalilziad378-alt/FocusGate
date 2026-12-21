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
class SessionClockInstrumentedTest {
    private lateinit var context: Context
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var statsPrefs: SharedPreferences
    private lateinit var statsContext: Context
    private val keys = listOf(
        "session_end_at",
        "session_end_elapsed_realtime",
        "session_boot_count"
    )
    private val original = mutableMapOf<String, Pair<Boolean, Any?>>()

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        prefs = context.getSharedPreferences("focusgate_settings", Context.MODE_PRIVATE)
        statsPrefs = context.getSharedPreferences("focusgate_stats_idempotency_test", Context.MODE_PRIVATE)
        statsPrefs.edit().clear().commit()
        statsContext = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = statsPrefs
        }
        keys.forEach { key -> original[key] = prefs.contains(key) to prefs.all[key] }
    }

    @After
    fun tearDown() {
        val editor = prefs.edit()
        keys.forEach { key ->
            val (existed, value) = original[key] ?: return@forEach
            if (!existed) {
                editor.remove(key)
            } else {
                when (value) {
                    is Long -> editor.putLong(key, value)
                    is Int -> editor.putInt(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is String -> editor.putString(key, value)
                    else -> editor.remove(key)
                }
            }
        }
        editor.commit()
        statsPrefs.edit().clear().commit()
    }

    @Test
    fun finishCountsAnInterruptedSessionOnlyOnce() {
        val startedAt = System.currentTimeMillis() - 10_000L
        statsPrefs.edit().putLong("session_end_at", startedAt + 20_000L).commit()

        FocusStatsManager.start(statsContext, startedAt)
        FocusStatsManager.finish(statsContext, completed = false, finishedAt = startedAt + 8_000L)
        FocusStatsManager.finish(statsContext, completed = true, finishedAt = startedAt + 12_000L)

        val stats = FocusStatsManager.read(statsContext)
        assertEquals(1, stats.sessionsStarted)
        assertEquals(0, stats.sessionsCompleted)
        assertEquals(1, stats.sessionsStoppedEarly)
        assertEquals(8L, stats.totalElapsedSeconds)
        assertEquals(1, stats.todaySessions)
        assertEquals(8L, stats.todayElapsedSeconds)
        assertFalse(statsPrefs.contains("session_start_at"))
    }

    @Test
    fun finishCountsACompletedSessionExactlyOnce() {
        val startedAt = System.currentTimeMillis() - 10_000L
        FocusStatsManager.start(statsContext, startedAt)

        FocusStatsManager.finish(
            statsContext,
            completed = true,
            finishedAt = startedAt + 9_000L
        )
        FocusStatsManager.finish(
            statsContext,
            completed = false,
            finishedAt = startedAt + 10_000L
        )

        val stats = FocusStatsManager.read(statsContext)
        assertEquals(1, stats.sessionsStarted)
        assertEquals(1, stats.sessionsCompleted)
        assertEquals(0, stats.sessionsStoppedEarly)
        assertEquals(9L, stats.totalElapsedSeconds)
        assertFalse(statsPrefs.contains("session_start_at"))
    }

    @Test
    fun finishRecordsInterruptedSessionWhenDeadlineWasAlreadyCleared() {
        val startedAt = System.currentTimeMillis() - 10_000L
        // A partial cleanup may clear the deadline before the service finishes.
        // The persisted statistics start marker must still be sufficient to close it.
        statsPrefs.edit().remove("session_end_at").commit()

        FocusStatsManager.start(statsContext, startedAt)
        FocusStatsManager.finish(
            statsContext,
            completed = false,
            finishedAt = startedAt + 8_000L
        )

        val stats = FocusStatsManager.read(statsContext)
        assertEquals(1, stats.sessionsStarted)
        assertEquals(0, stats.sessionsCompleted)
        assertEquals(1, stats.sessionsStoppedEarly)
        assertEquals(8L, stats.totalElapsedSeconds)
        assertFalse(statsPrefs.contains("session_start_at"))
    }

    @Test
    fun clearRemovesWallAndMonotonicDeadlinesAndCannotResurrectSession() {
        prefs.edit()
            .putLong("session_end_at", System.currentTimeMillis() + 120_000L)
            .putLong("session_end_elapsed_realtime", android.os.SystemClock.elapsedRealtime() + 120_000L)
            .putInt("session_boot_count", 1)
            .commit()

        SessionClock.clear(context)

        assertEquals(0L, prefs.getLong("session_end_at", 0L))
        assertFalse(prefs.contains("session_end_elapsed_realtime"))
        assertFalse(prefs.contains("session_boot_count"))
        assertEquals(0L, SessionClock.remainingMillis(context))
        assertFalse(SessionClock.isActive(context))
        assertEquals(
            "A read after clear must not recreate the wall-clock deadline",
            0L,
            prefs.getLong("session_end_at", 0L)
        )
    }

    @Test
    fun startingAgainAfterClearCreatesAnIndependentActiveDeadline() {
        SessionClock.start(context, 120_000L)
        assertTrue(SessionClock.remainingMillis(context) > 0L)

        SessionClock.clear(context)
        assertEquals(0L, SessionClock.remainingMillis(context))
        assertEquals(0L, prefs.getLong("session_end_at", 0L))

        SessionClock.start(context, 90_000L)
        assertTrue(SessionClock.isActive(context))
        assertTrue(SessionClock.remainingMillis(context) > 0L)
    }
}
