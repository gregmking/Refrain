package com.gregmking.refrain.library.model

/** How audio files map to the switchable folders in Settings › Music folders. */
object FolderRules {
    /**
     * Top-level folders ("Music", "Download", "Recordings") are the unit users think in.
     * App folders under Android/ (e.g. WhatsApp audio) are kept separate at their own path.
     */
    fun folderKey(relativePath: String): String {
        val trimmed = relativePath.trim('/')
        if (trimmed.isEmpty()) return "/"
        val top = trimmed.substringBefore('/')
        return if (top.equals("Android", ignoreCase = true)) trimmed else top
    }

    /** First-run default: only Music/ is included. */
    fun enabledByDefault(folderKey: String): Boolean = folderKey.equals("Music", ignoreCase = true)
}
