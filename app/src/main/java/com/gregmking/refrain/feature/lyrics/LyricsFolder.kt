package com.gregmking.refrain.feature.lyrics

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The folder the user let Refrain read .lrc files from (Settings › Lyrics files). Android's music
 * permission covers audio files only, so lyrics files next to songs need the user to grant a
 * folder through the system picker. The grant itself is the setting: Android keeps it.
 */
@Singleton
class LyricsFolder @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val _uri = MutableStateFlow(granted())
    val uri: StateFlow<Uri?> = _uri.asStateFlow()

    /** Keeps the folder the user picked, in place of any earlier one. */
    fun set(tree: Uri) {
        val resolver = context.contentResolver
        runCatching { resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .onFailure { return }
        resolver.persistedUriPermissions.filter { it.uri.authority == AUTHORITY && it.uri != tree }.forEach {
            try { resolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) {}
        }
        _uri.value = granted()
    }

    fun clear() {
        _uri.value?.let {
            try { context.contentResolver.releasePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) {}
        }
        _uri.value = granted()
    }

    private fun granted(): Uri? = context.contentResolver.persistedUriPermissions
        .firstOrNull { it.isReadPermission && it.uri.authority == AUTHORITY }?.uri

    companion object {
        /** Folders on the phone's storage and memory cards, as the system picker grants them. */
        const val AUTHORITY = "com.android.externalstorage.documents"

        /** Where the picker opens: the Music folder (the top of the storage can't be chosen). */
        val START: Uri = DocumentsContract.buildDocumentUri(AUTHORITY, "primary:Music")

        /** The folder's path for display, as "Music"; empty for the top of the storage. */
        fun name(tree: Uri): String =
            runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()?.substringAfter(':').orEmpty()

        /**
         * The storage provider's document id of a song's .lrc file: same folder and name,
         * ending in .lrc. [volume] is MediaStore's volume name ("external_primary", or a card's
         * "1a2b-3c4d"); [relativePath] as MediaStore gives it ("Music/Album/").
         */
        fun lrcDocumentId(volume: String, relativePath: String, fileName: String): String {
            val root = if (volume == "external_primary" || volume == "external") "primary" else volume.uppercase()
            val dir = relativePath.trim('/').let { if (it.isEmpty()) "" else "$it/" }
            return "$root:$dir${fileName.substringBeforeLast('.')}.lrc"
        }
    }
}
