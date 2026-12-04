package com.nevoit.cirro.playback

import com.nevoit.cirro.lyrics.model.Lyrics

internal class PlayerLyricsPanelState(
    val selected: Boolean,
    result: Result<Lyrics>?,
) {
    private val loading = result == null
    val hasLyrics = result?.getOrNull()?.let {
        !it.instrumental && it.lines.isNotEmpty()
    } == true

    val canToggle: Boolean get() = selected || loading || hasLyrics
    val showPanel: Boolean get() = selected && (loading || hasLyrics)
    val showLyrics: Boolean get() = selected && hasLyrics

    fun toggle(): Boolean = if (canToggle) !selected else selected
}
