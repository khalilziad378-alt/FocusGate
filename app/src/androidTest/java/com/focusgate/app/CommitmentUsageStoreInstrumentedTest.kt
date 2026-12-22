package com.focusgate.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CommitmentUsageStoreInstrumentedTest {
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
    fun usageAccumulatesIndependentlyForEachPackage() {
        CommitmentUsageStore.addUsage(isolatedContext, "com.example.reader", 1_500L)
        CommitmentUsageStore.addUsage(isolatedContext, "com.example.reader", 2_500L)
        CommitmentUsageStore.addUsage(isolatedContext, "com.example.notes", 700L)
        CommitmentUsageStore.addUsage(isolatedContext, "com.example.reader", -100L)

        assertEquals(4_000L, CommitmentUsageStore.usedMillis(isolatedContext, "com.example.reader"))
        assertEquals(700L, CommitmentUsageStore.usedMillis(isolatedContext, "com.example.notes"))
    }

    @Test
    fun resetClearsAllPerAppUsageForTheSession() {
        CommitmentUsageStore.addUsage(isolatedContext, "com.example.reader", 30_000L)
        CommitmentUsageStore.addUsage(isolatedContext, "com.example.notes", 45_000L)

        testPreferences.edit()
            .putBoolean(FocusServiceReadiness.KEY_COMMITMENT_ACCESSIBILITY_LOST, true)
            .commit()

        CommitmentUsageStore.reset(isolatedContext)

        assertEquals(0L, CommitmentUsageStore.usedMillis(isolatedContext, "com.example.reader"))
        assertEquals(0L, CommitmentUsageStore.usedMillis(isolatedContext, "com.example.notes"))
        assertEquals(
            false,
            testPreferences.getBoolean(FocusServiceReadiness.KEY_COMMITMENT_ACCESSIBILITY_LOST, false)
        )
    }

    private companion object {
        const val STORE_PREFS = "focusgate_settings"
        const val TEST_PREFS = "commitment_usage_store_instrumented_test"
    }
}
