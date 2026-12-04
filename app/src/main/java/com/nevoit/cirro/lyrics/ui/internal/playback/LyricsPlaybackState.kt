package com.nevoit.cirro.lyrics.ui.internal.playback

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLine
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLyrics
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeLine

/** One playback owner per view; prepared geometry may be shared by independent clocks. */
internal class LyricsPlaybackState(prepared: PreparedLyrics, val predictiveTiming: Boolean = false) {
    val motionRevision = mutableIntStateOf(0)
    private val rows = prepared.allLines.flatMap { it.rows }.associateWith { RowPlaybackState() }
    private val lines = prepared.allLines.associateWith {
        LinePlaybackState(it.source !is KaraokeLine.AccompanimentKaraokeLine)
    }

    fun row(row: PreparedRow): RowPlaybackState = rows.getValue(row)
    fun line(line: PreparedLine): LinePlaybackState = lines.getValue(line)
}

internal class RowPlaybackState {
    val time = mutableIntStateOf(Int.MIN_VALUE)
    val finishAt = mutableStateOf<Int?>(null)
    // MAX waits for selection. MIN uses the unshifted timed sweep, including on seek.
    val sweepSelectedAt = mutableIntStateOf(Int.MIN_VALUE)

    // Static rows must not subscribe their draw scope to a clock whose value cannot affect pixels.
    fun drawTime(animated: Boolean): Int = when {
        !animated -> Int.MAX_VALUE
        sweepSelectedAt.intValue == Int.MAX_VALUE && finishAt.value == null -> Int.MIN_VALUE
        else -> time.intValue
    }
}

internal class LinePlaybackState(visible: Boolean) {
    val visible = mutableStateOf(visible)
}
