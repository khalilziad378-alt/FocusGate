package com.focusgate.app

/**
 * Validation for user-selected audio document metadata.
 *
 * All methods are pure so the acceptance rules can be covered by local unit tests.
 * A missing MIME type or size is treated as unknown because some document providers
 * do not publish those metadata fields; the Android content URI and grant are still required.
 */
internal object SoundFileSelectionPolicy {
    const val MAX_FILE_SIZE_BYTES = 25L * 1024L * 1024L
    private const val MAX_RAW_NAME_LENGTH = 256
    private const val MAX_DISPLAY_NAME_LENGTH = 100

    fun isAllowedUri(scheme: String?, authority: String?): Boolean =
        scheme.equals("content", ignoreCase = true) && !authority.isNullOrBlank()

    fun hasRequiredGrantFlags(flags: Int, readFlag: Int, persistableFlag: Int): Boolean =
        flags and readFlag != 0 && flags and persistableFlag != 0

    fun isAllowedMimeType(mimeType: String?): Boolean =
        mimeType.isNullOrBlank() || mimeType.startsWith("audio/", ignoreCase = true)

    fun isAllowedFileSize(sizeBytes: Long?): Boolean =
        sizeBytes == null || sizeBytes < 0L || sizeBytes <= MAX_FILE_SIZE_BYTES

    fun sanitizeDisplayName(displayName: String?, fallback: String?): String {
        val source = (displayName?.takeIf { it.isNotBlank() } ?: fallback.orEmpty())
            .take(MAX_RAW_NAME_LENGTH)
        return source
            .filterNot { Character.isISOControl(it) }
            .take(MAX_DISPLAY_NAME_LENGTH)
            .ifBlank { "ملف صوتي مخصص" }
    }
}
