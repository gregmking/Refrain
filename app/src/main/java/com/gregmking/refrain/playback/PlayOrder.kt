package com.gregmking.refrain.playback

import androidx.media3.common.C
import androidx.media3.common.Player

/** The queue's window indices in the order they play, shuffled or not. */
fun Player.playOrder(): List<Int> {
    val timeline = currentTimeline
    val shuffle = shuffleModeEnabled
    val order = ArrayList<Int>(timeline.windowCount)
    var index = if (timeline.isEmpty) C.INDEX_UNSET else timeline.getFirstWindowIndex(shuffle)
    while (index != C.INDEX_UNSET) {
        order += index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
    }
    return order
}
