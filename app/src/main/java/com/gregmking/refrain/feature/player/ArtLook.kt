package com.gregmking.refrain.feature.player

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import com.gregmking.refrain.core.design.ArtEdges
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.File

/**
 * Everything Now Playing takes from one cover: the decoded image and its sampled edges. Loaded
 * together and shown only once both are in hand, so the cover, its reflections, the page colors
 * and light or dark all change in the same frame instead of one after another.
 */
@Immutable
class ArtLook(val file: File?, val albumId: Long?, val sizePx: Int, val image: ImageBitmap?, val edges: ArtEdges?) {
    fun isFor(file: File?, albumId: Long?, sizePx: Int) = file == this.file && albumId == this.albumId && sizePx == this.sizePx
}

object ArtLooks {
    private class Loaded(val image: ImageBitmap, val edges: ArtEdges?)

    private val cache = LruCache<String, Loaded>(4)

    private fun key(file: File, sizePx: Int) = "${file.path}@$sizePx"

    /** Already loaded: no wait, so reopening Now Playing shows the cover in its first frame. */
    fun cached(file: File?, albumId: Long?, sizePx: Int): ArtLook? {
        if (file == null) return ArtLook(null, albumId, sizePx, null, null)
        val loaded = cache.get(key(file, sizePx)) ?: return null
        return ArtLook(file, albumId, sizePx, loaded.image, loaded.edges)
    }

    suspend fun load(context: Context, file: File?, albumId: Long?, sizePx: Int): ArtLook {
        cached(file, albumId, sizePx)?.let { return it }
        checkNotNull(file)
        return coroutineScope {
            val edges = async { ArtEdges.of(file) }
            val image = async { decode(context, file, sizePx) }
            ArtLook(file, albumId, sizePx, image.await(), edges.await())
        }.also { look -> look.image?.let { cache.put(key(file, sizePx), Loaded(it, look.edges)) } }
    }

    /** Loads a cover ahead of time (the next and previous songs'), so skipping to it is instant. */
    suspend fun prefetch(context: Context, file: File, sizePx: Int) {
        load(context, file, null, sizePx)
    }

    private suspend fun decode(context: Context, file: File, sizePx: Int): ImageBitmap? {
        val request = ImageRequest.Builder(context).data(file).size(sizePx).build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
        return result.image.toBitmap().asImageBitmap()
    }
}

/**
 * The look for [file], held on the previous one until the new one has loaded: the page never
 * shows a new cover with the old cover's colors, or the other way round.
 */
@Composable
fun rememberArtLook(file: File?, albumId: Long?, sizePx: Int): State<ArtLook?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(ArtLooks.cached(file, albumId, sizePx)) }
    LaunchedEffect(file, albumId, sizePx) {
        if (state.value?.isFor(file, albumId, sizePx) != true) state.value = ArtLooks.load(context, file, albumId, sizePx)
    }
    return state
}

/**
 * A change of [ArtLook], crossfaded: the new cover fades in over the old one over [progress], and
 * the page's colors blend over the same spec in the same frame (see AlbumTheme), so the two move
 * together. The first look snaps in, as AlbumTheme's first colors do.
 */
@Stable
class ArtFade(initial: ArtLook?) {
    var from by mutableStateOf<ArtLook?>(null)
        private set
    var to by mutableStateOf(initial)
        private set
    val progress = Animatable(1f)

    /** The look the page mostly shows: the old one until halfway, then the new. */
    val dominant: ArtLook? get() = if (from != null && progress.value < 0.5f) from else to

    suspend fun show(look: ArtLook?, spec: AnimationSpec<Float>) {
        if (look === to) return
        if (to == null || look == null) {
            from = null
            to = look
            progress.snapTo(1f)
            return
        }
        // Mid-change, the outgoing layer is whichever of the two shows more right now.
        if (from == null || progress.value >= 0.5f) from = to
        to = look
        progress.snapTo(0f)
        progress.animateTo(1f, spec)
        from = null
    }

    /** Draws [content] for the old look, then the new one over it at the fade's progress. */
    @Composable
    fun Layers(content: @Composable (look: ArtLook, alpha: () -> Float) -> Unit) {
        for (look in listOfNotNull(from, to)) key(look) {
            content(look) { if (look === to && from != null) progress.value else 1f }
        }
    }
}

@Composable
fun rememberArtFade(look: ArtLook?, spec: AnimationSpec<Float>): ArtFade {
    val fade = remember { ArtFade(look) }
    LaunchedEffect(look) { fade.show(look, spec) }
    return fade
}
