package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Test

class CommitmentAppSlotsTest {
    @Test
    fun selectedPackagesUsesOnlyThreeNonBlankSlots() {
        assertEquals(
            setOf("com.example.reader", "com.example.notes"),
            CommitmentAppSlots.selectedPackages(
                listOf(" com.example.reader ", "", "com.example.notes", "com.example.ignored")
            )
        )
    }

    @Test
    fun selectedPackagesRemovesDuplicatesAndNullValues() {
        assertEquals(
            setOf("com.example.reader"),
            CommitmentAppSlots.selectedPackages(
                listOf("com.example.reader", null, "com.example.reader")
            )
        )
    }
}
