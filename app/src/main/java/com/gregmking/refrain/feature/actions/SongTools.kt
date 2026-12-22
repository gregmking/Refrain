package com.gregmking.refrain.feature.actions

import android.content.ActivityNotFoundException
import android.content.res.Resources
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.text.format.Formatter
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.trackLength
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** What the file itself says about its audio; read on demand for Song info. */
data class AudioDetails(val sampleRateHz: Int? = null, val bitsPerSample: Int? = null, val bitrate: Int? = null)

/** Song info, sharing and deleting: the song actions that work on the file. */
@HiltViewModel
class SongToolsViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    suspend fun song(id: Long): SongEntity? = library.song(id)

    suspend fun details(context: Context, song: SongEntity): AudioDetails = withContext(Dispatchers.IO) {
        runCatching {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(context, song.uri.toUri())
                AudioDetails(
                    sampleRateHz = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull(),
                    bitsPerSample = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull(),
                    bitrate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull(),
                )
            }
        }.getOrDefault(AudioDetails())
    }

    /** The system share sheet, with the file itself. */
    fun share(context: Context, id: Long) = viewModelScope.launch {
        val song = song(id) ?: return@launch
        val uri = song.uri.toUri()
        val send = Intent(Intent.ACTION_SEND)
            .setType(song.mime ?: "audio/*")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The clip lets the share sheet itself read the file, so it shows the file's name.
        send.clipData = ClipData.newUri(context.contentResolver, song.fileName, uri)
        val chooser = Intent.createChooser(send, song.title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { context.startActivity(chooser) } catch (_: ActivityNotFoundException) {}
    }

    /** After a delete: drop the song from the queue now, and from the library on the next check. */
    fun deleted(id: Long) {
        playback.player.value?.let { player ->
            for (i in player.mediaItemCount - 1 downTo 0) {
                if (player.getMediaItemAt(i).mediaId == id.toString()) player.removeMediaItem(i)
            }
        }
        library.refresh()
    }

    /** Re-syncs the library when an already-removed file causes MediaStore.createDeleteRequest to fail. */
    fun refreshLibrary() = library.refresh()
}

/**
 * Deleting goes through Android's own confirmation ("Allow Refrain to delete this audio file?"),
 * so there's no dialog of ours. [onDeleted] runs once the user agrees; [onFailed] runs when
 * MediaStore can't start the request (e.g. the file is already gone).
 */
@Composable
fun rememberSongDelete(onDeleted: (Long) -> Unit, onFailed: (Long) -> Unit = {}): (Long) -> Unit {
    val context = LocalContext.current
    // Survives the activity being recreated (rotation) while Android's dialog is up.
    var pending by rememberSaveable { mutableLongStateOf(-1L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && pending >= 0) onDeleted(pending)
        pending = -1L
    }
    return { id ->
        // Throws when the file is already gone from MediaStore: refresh so stale rows clear out.
        runCatching { MediaStore.createDeleteRequest(context.contentResolver, listOf(songUri(id))) }
            .onSuccess { request ->
                pending = id
                launcher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }
            .onFailure {
                Log.w("SongTools", "Couldn't ask to delete a song", it)
                onFailed(id)
            }
    }
}

private fun songUri(id: Long): Uri =
    android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), id)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongInfoSheet(songId: Long, onDismiss: () -> Unit) {
    val vm: SongToolsViewModel = hiltViewModel()
    val context = LocalContext.current
    val song by produceState<SongEntity?>(null, songId) { value = vm.song(songId) }
    val details by produceState(AudioDetails(), song) { song?.let { value = vm.details(context, it) } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.song_info),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            val s = song ?: return@Column
            // Selectable, so a path or title can be copied.
            SelectionContainer {
                Column {
                    InfoRow(R.string.info_title, s.title)
                    InfoRow(R.string.info_artist, s.artist)
                    InfoRow(R.string.info_album, s.album)
                    s.albumArtistTag?.takeIf { it != s.artist }?.let { InfoRow(R.string.info_album_artist, it) }
                    s.trackNo?.let { track ->
                        val disc = s.discNo
                        InfoRow(
                            R.string.info_track,
                            if (disc != null && disc > 1) stringResource(R.string.info_track_on_disc, track, disc) else track.toString(),
                        )
                    }
                    s.year?.let { InfoRow(R.string.info_year, it.toString()) }
                    InfoRow(R.string.info_length, trackLength(s.durationMs))
                    InfoRow(R.string.info_format, format(LocalResources.current, s, details))
                    InfoRow(R.string.info_size, Formatter.formatFileSize(context, s.size))
                    InfoRow(R.string.info_location, s.relativePath + s.fileName)
                    if (s.dateAdded > 0) {
                        InfoRow(R.string.info_added, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(s.dateAdded * 1000)))
                    }
                }
            }
        }
    }
}

/** "FLAC · 44.1 kHz · 16-bit · 912 kbps", with whatever the file reports, in the phone's number format. */
private fun format(res: Resources, song: SongEntity, d: AudioDetails): String {
    val number = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }
    return listOfNotNull(
        song.fileName.substringAfterLast('.', "").uppercase(Locale.ROOT).ifBlank { null },
        d.sampleRateHz?.let { res.getString(R.string.info_sample_rate, number.format(it / 1000.0)) },
        d.bitsPerSample?.let { res.getString(R.string.info_bit_depth, it) },
        d.bitrate?.let { res.getString(R.string.info_bitrate, number.format(it / 1000)) },
    ).joinToString(" · ")
}

@Composable
private fun InfoRow(label: Int, value: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
