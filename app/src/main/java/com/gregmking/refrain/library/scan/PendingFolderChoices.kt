package com.gregmking.refrain.library.scan

/**
 * Folder switches restored from a backup before their folder was on this phone (copied over
 * later, or on a card that's out). The scan that first finds such a folder takes its switch from
 * here instead of the default, then forgets it.
 */
interface PendingFolderChoices {
    /** Folder path to whether it should be on. */
    suspend fun pendingFolders(): Map<String, Boolean>

    suspend fun forgetPendingFolders(paths: Set<String>)

    /** None waiting, for tests and anywhere restores don't apply. */
    object None : PendingFolderChoices {
        override suspend fun pendingFolders(): Map<String, Boolean> = emptyMap()
        override suspend fun forgetPendingFolders(paths: Set<String>) = Unit
    }
}
