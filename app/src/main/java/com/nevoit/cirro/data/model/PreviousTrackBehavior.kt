package com.nevoit.cirro.data.model

import androidx.media3.common.C

enum class PreviousTrackBehavior(
    val displayName: String,
    internal val maxSeekToPreviousPositionMs: Long,
) {
    RestartCurrent("优先重播当前歌曲", C.DEFAULT_MAX_SEEK_TO_PREVIOUS_POSITION_MS),

    // Media3 switches tracks while position <= threshold; zero would force restarts after playback begins.
    PreviousTrack("直接切换", Long.MAX_VALUE),
}
