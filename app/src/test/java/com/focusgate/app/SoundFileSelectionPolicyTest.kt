package com.focusgate.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundFileSelectionPolicyTest {
    @Test
    fun acceptsOnlyContentUrisWithAuthority() {
        assertTrue(SoundFileSelectionPolicy.isAllowedUri("content", "documents"))
        assertTrue(SoundFileSelectionPolicy.isAllowedUri("CONTENT", "provider"))
        assertFalse(SoundFileSelectionPolicy.isAllowedUri("file", "documents"))
        assertFalse(SoundFileSelectionPolicy.isAllowedUri("https", "example.com"))
        assertFalse(SoundFileSelectionPolicy.isAllowedUri("content", null))
        assertFalse(SoundFileSelectionPolicy.isAllowedUri("content", " "))
    }

    @Test
    fun requiresBothReadAndPersistableGrantFlags() {
        val read = 1
        val persistable = 2
        assertTrue(SoundFileSelectionPolicy.hasRequiredGrantFlags(read or persistable, read, persistable))
        assertFalse(SoundFileSelectionPolicy.hasRequiredGrantFlags(read, read, persistable))
        assertFalse(SoundFileSelectionPolicy.hasRequiredGrantFlags(persistable, read, persistable))
        assertFalse(SoundFileSelectionPolicy.hasRequiredGrantFlags(0, read, persistable))
    }

    @Test
    fun allowsAudioAndUnknownMimeButRejectsKnownNonAudio() {
        assertTrue(SoundFileSelectionPolicy.isAllowedMimeType("audio/mpeg"))
        assertTrue(SoundFileSelectionPolicy.isAllowedMimeType("AUDIO/OGG"))
        assertTrue(SoundFileSelectionPolicy.isAllowedMimeType(null))
        assertTrue(SoundFileSelectionPolicy.isAllowedMimeType(""))
        assertFalse(SoundFileSelectionPolicy.isAllowedMimeType("image/png"))
        assertFalse(SoundFileSelectionPolicy.isAllowedMimeType("application/pdf"))
    }

    @Test
    fun enforcesMaximumKnownFileSize() {
        assertTrue(SoundFileSelectionPolicy.isAllowedFileSize(null))
        assertTrue(SoundFileSelectionPolicy.isAllowedFileSize(-1L))
        assertTrue(SoundFileSelectionPolicy.isAllowedFileSize(SoundFileSelectionPolicy.MAX_FILE_SIZE_BYTES))
        assertFalse(SoundFileSelectionPolicy.isAllowedFileSize(SoundFileSelectionPolicy.MAX_FILE_SIZE_BYTES + 1L))
    }

    @Test
    fun sanitizesAndCapsProviderDisplayNames() {
        assertEquals(
            "lecture.mp3",
            SoundFileSelectionPolicy.sanitizeDisplayName("lecture\n.mp3", null)
        )
        assertEquals(
            "fallback.ogg",
            SoundFileSelectionPolicy.sanitizeDisplayName(null, "fallback.ogg")
        )
        assertEquals(
            "ملف صوتي مخصص",
            SoundFileSelectionPolicy.sanitizeDisplayName("\u0000\n", null)
        )
        assertEquals(100, SoundFileSelectionPolicy.sanitizeDisplayName("a".repeat(150), null).length)
    }
}
