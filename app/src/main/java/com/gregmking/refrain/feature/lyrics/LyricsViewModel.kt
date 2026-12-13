package com.gregmking.refrain.feature.lyrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** What the lyrics view shows. */
sealed interface LyricsState {
    data object Loading : LyricsState
    data class Found(val lyrics: Lyrics) : LyricsState
    data object NotFound : LyricsState
    data object Offline : LyricsState
    data object Failed : LyricsState
}

/**
 * The current song's lyrics, looked up as soon as the song changes so the view is ready when
 * it's opened. With no connection it waits and tries again the moment one comes back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(private val repository: LyricsRepository) : ViewModel() {
    private val request = MutableStateFlow<LyricsRequest?>(null)
    private val retries = MutableStateFlow(0)

    val state: StateFlow<LyricsState> = combine(request, retries) { song, _ -> song }
        .flatMapLatest { song ->
            if (song == null) flowOf<LyricsState>(LyricsState.NotFound) else flow<LyricsState> {
                while (true) {
                    emit(LyricsState.Loading)
                    when (val result = repository.load(song)) {
                        is LyricsResult.Found -> { emit(LyricsState.Found(result.lyrics)); return@flow }
                        LyricsResult.NotFound -> { emit(LyricsState.NotFound); return@flow }
                        LyricsResult.Offline -> emit(LyricsState.Offline)
                        LyricsResult.Failed -> emit(LyricsState.Failed)
                    }
                    // Offline or failed: wait for a connection to come (back), then try again.
                    if (repository.isOnline()) repository.online.filter { !it }.first()
                    repository.online.filter { it }.first()
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsState.Loading)

    fun show(song: LyricsRequest) { if (request.value != song) request.value = song }

    fun retry() { retries.value++ }
}
