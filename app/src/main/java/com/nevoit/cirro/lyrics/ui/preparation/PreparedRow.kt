package com.nevoit.cirro.lyrics.ui.preparation

import androidx.compose.ui.geometry.Rect

class PreparedRow
internal constructor(
    val runs: List<PreparedProfileRun>,
    val bounds: Rect,
    val rtl: Boolean,
    val start: Int,
    val end: Int,
    val sweepEnd: Int,
    val animated: Boolean,
    internal val windows: List<RenderWindow>,
    val sweepStarts: IntArray,
    val sweepEnds: IntArray,
    internal val sweepTargets: FloatArray,
    internal val sweepInitialCenter: Float,
    internal val sweepFinalCenter: Float,
    val top: Float,
    val height: Float,
    val phoneticHeight: Float,
    val sweepFadeWidth: Float,
    internal val lastSweepFinishDelta: Float = 0f,
)
