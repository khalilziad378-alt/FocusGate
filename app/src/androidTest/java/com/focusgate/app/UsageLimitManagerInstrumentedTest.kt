package com.focusgate.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UsageLimitManagerInstrumentedTest {
    private lateinit var preferences: SharedPreferences
    private lateinit var context: Context

    @Before
    fun setUp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        preferences = target.getSharedPreferences(TEST_PREFS, Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        context = object : ContextWrapper(target) {
            override fun getApplicationContext(): Context = this

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                if (name == MAIN_PREFS) preferences else super.getSharedPreferences(name, mode)
        }
    }

    @After
    fun tearDown() {
        preferences.edit().clear().commit()
    }

    @Test
    fun disabledFeatureDoesNotPersistLaunchObservations() {
        UsageLimitManager.save(context, AppUsageLimit(APP_ONE, launchesPerDay = 2))
        preferences.edit()
            .putBoolean(KEY_ENABLED, false)
            .putString(KEY_COUNTS_DAY, UsageLimitDayClock.dayKey(context))
            .putString(KEY_COUNTS, JSONObject().put(APP_ONE, 9).toString())
            .commit()

        UsageLimitManager.recordLaunch(context, APP_ONE)

        assertEquals(0, UsageLimitManager.launchesToday(context, APP_ONE))
        assertFalse(preferences.contains(KEY_COUNTS))
        assertFalse(preferences.contains(KEY_COUNTS_DAY))
    }

    @Test
    fun onlyAppsWithAnExplicitLaunchLimitAreRecorded() {
        preferences.edit().putBoolean(KEY_ENABLED, true).commit()
        UsageLimitManager.save(context, AppUsageLimit(APP_ONE, launchesPerDay = 2))
        UsageLimitManager.save(context, AppUsageLimit(APP_TWO, minutesPerDay = 30))

        UsageLimitManager.recordLaunch(context, APP_ONE)
        UsageLimitManager.recordLaunch(context, APP_TWO)
        UsageLimitManager.recordLaunch(context, APP_THREE)

        assertEquals(1, UsageLimitManager.launchesToday(context, APP_ONE))
        assertEquals(0, UsageLimitManager.launchesToday(context, APP_TWO))
        assertEquals(0, UsageLimitManager.launchesToday(context, APP_THREE))
        val stored = JSONObject(preferences.getString(KEY_COUNTS, "{}") ?: "{}")
        assertEquals(1, stored.length())
        assertTrue(stored.has(APP_ONE))
        assertFalse(stored.has(APP_TWO))
        assertFalse(stored.has(APP_THREE))
    }

    @Test
    fun disablingLimitsClearsDailyLaunchHistory() {
        preferences.edit().putBoolean(KEY_ENABLED, true).commit()
        UsageLimitManager.save(context, AppUsageLimit(APP_ONE, launchesPerDay = 2))
        UsageLimitManager.recordLaunch(context, APP_ONE)
        assertTrue(preferences.contains(KEY_COUNTS))

        UsageLimitManager.setEnabled(context, false)

        assertFalse(preferences.contains(KEY_COUNTS))
        assertFalse(preferences.contains(KEY_COUNTS_DAY))
        assertEquals(0, UsageLimitManager.launchesToday(context, APP_ONE))
    }

    @Test
    fun aNewLaunchLimitDoesNotInheritEarlierUnscopedObservations() {
        val day = UsageLimitDayClock.dayKey(context)
        preferences.edit()
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_COUNTS_DAY, day)
            .putString(KEY_COUNTS, JSONObject().put(APP_ONE, 17).toString())
            .commit()

        UsageLimitManager.save(context, AppUsageLimit(APP_ONE, launchesPerDay = 3))

        assertEquals(0, UsageLimitManager.launchesToday(context, APP_ONE))
        UsageLimitManager.recordLaunch(context, APP_ONE)
        assertEquals(1, UsageLimitManager.launchesToday(context, APP_ONE))
    }

    @Test
    fun removingAnAppsLaunchLimitRemovesItsStoredCount() {
        preferences.edit().putBoolean(KEY_ENABLED, true).commit()
        UsageLimitManager.save(context, AppUsageLimit(APP_ONE, launchesPerDay = 3))
        UsageLimitManager.recordLaunch(context, APP_ONE)

        UsageLimitManager.save(context, AppUsageLimit(APP_ONE, minutesPerDay = 15))

        assertEquals(0, UsageLimitManager.launchesToday(context, APP_ONE))
    }

    @Test
    fun theAllowedLaunchCountIsNotBlockedUntilTheNextLaunch() {
        preferences.edit().putBoolean(KEY_ENABLED, true).commit()
        UsageLimitManager.save(context, AppUsageLimit(APP_ONE, launchesPerDay = 2))
        val today = UsageLimitDayClock.dayKey(context)

        preferences.edit()
            .putString(KEY_COUNTS_DAY, today)
            .putString(KEY_COUNTS, JSONObject().put(APP_ONE, 2).toString())
            .commit()
        assertFalse(UsageLimitManager.isDailyLaunchLimitReached(context, APP_ONE))

        preferences.edit()
            .putString(KEY_COUNTS, JSONObject().put(APP_ONE, 3).toString())
            .commit()
        assertTrue(UsageLimitManager.isDailyLaunchLimitReached(context, APP_ONE))
    }

    private companion object {
        const val MAIN_PREFS = "focusgate_settings"
        const val TEST_PREFS = "usage_limit_manager_instrumented_test"
        const val KEY_ENABLED = "usage_limits_enabled"
        const val KEY_COUNTS = "app_launch_counts"
        const val KEY_COUNTS_DAY = "app_launch_counts_day"
        const val APP_ONE = "com.example.limit.one"
        const val APP_TWO = "com.example.limit.two"
        const val APP_THREE = "com.example.unconfigured"
    }
}
