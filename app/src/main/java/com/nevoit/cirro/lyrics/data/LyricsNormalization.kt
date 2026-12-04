package com.nevoit.cirro.lyrics.data

import com.nevoit.cirro.lyrics.model.Lyrics

internal fun Lyrics.normalizeInstrumentalPlaceholder(): Lyrics {
    val text = lines.singleOrNull()?.text ?: return this
    if ("纯音乐" !in text && "純音樂" !in text) return this
    return copy(lines = emptyList(), instrumental = true)
}
