package com.gregmking.refrain.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException

/**
 * Album covers for Android Auto. Covers live in Refrain's private files, which Auto can't
 * open, so this hands them out read-only, by file name, to Auto (checked: see [CarIds.isCar])
 * and nothing else.
 */
class ArtProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException()
        if (mode != "r") throw SecurityException("Read-only")
        val caller = callingPackage
        if (caller != context.packageName && !CarIds.isCar(context, caller, Binder.getCallingUid())) throw SecurityException("Not for $caller")
        val name = uri.lastPathSegment?.takeIf { NAME.matches(it) } ?: throw FileNotFoundException()
        val file = File(File(context.filesDir, "art"), name)
        if (!file.isFile) throw FileNotFoundException()
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "image/webp"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        private val NAME = Regex("[A-Za-z0-9_-]+_[ml]\\.webp")

        fun uri(context: Context, fileName: String): Uri? =
            if (NAME.matches(fileName)) "content://${context.packageName}.art/$fileName".toUri() else null
    }
}
