package com.nevoit.cirro.lyrics.ui.internal.rendering

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.nevoit.cirro.lyrics.ui.internal.effects.*
import com.nevoit.cirro.lyrics.ui.internal.playback.LyricsPlaybackState
import com.nevoit.cirro.lyrics.ui.internal.playback.RowPlaybackState
import com.nevoit.cirro.lyrics.ui.preparation.PreparedGroup
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow
import kotlinx.coroutines.flow.collectLatest

internal class LyricsWordMotion(val group: PreparedGroup, row: PreparedRow, density: Float) {
    val originX = group.staticPosition.x
    val originY = row.top + row.phoneticHeight
    val width = group.textWidth
    val height = group.units.maxOf { it.position.y - originY + it.text.height }
    val poses = Array(group.units.size) { index ->
        val unit = group.units[index]
        LyricsGlyphPose(unit.text.width, unit.text.height, unit.position.x - originX, unit.position.y - originY)
    }
    private val saved = Array(poses.size) { i -> poses[i].let { LyricsGlyphPose(it.width, it.height, it.baseX, it.baseY) } }
    private val lift = if (group.effects.lift) LyricsTextEffects.LiftPoints * density else 0f
    private val effect = if (group.awesome) group.wordEffect else null
    private val glyphs = effect?.takeIf { group.effects.scale }?.let { word ->
        Array(poses.size) { i -> LyricsGlyphEffect(word, i, width, height, poses[i], lift) }
    }
    private val started = LongArray(poses.size) { Long.MIN_VALUE }
    private var wordStarted = Long.MIN_VALUE
    private var resetting = Long.MIN_VALUE
    private var resetGlow = 0f
    var glow = 0f
        private set
    var active = false
        private set
    val combined: Boolean get() = glyphs == null && group.commonSource
    val uniformLift: Float get() = poses[0].y - poses[0].baseY

    fun clear() {
        poses.forEach { it.reset() }
        started.fill(Long.MIN_VALUE)
        wordStarted = Long.MIN_VALUE; resetting = Long.MIN_VALUE
        glow = 0f; active = false
    }

    fun deselect(now: Long) {
        sample(now)
        for (i in poses.indices) saved[i].copyFrom(poses[i])
        resetGlow = glow
        resetting = now
        active = true
    }

    fun activate(time: Int, now: Long): Boolean {
        var changed = false
        val drawTime = time.toLong() + LyricsTextEffects.HeadstartMillis
        if (effect != null) {
            if (wordStarted == Long.MIN_VALUE && drawTime >= group.start) {
                wordStarted = if (drawTime >= group.end) settledStart(now, effect.end) else now
                changed = true
            }
        }
        if (glyphs == null && group.effects.lift) for (i in poses.indices) {
            val timing = group.units[i].text.animation
            if (started[i] == Long.MIN_VALUE && drawTime >= timing.start) {
                started[i] = if (drawTime >= timing.end) {
                    settledStart(now, LyricsTextEffects.liftSpring.duration)
                } else now
                changed = true
            }
        }
        return changed
    }

    private fun settledStart(now: Long, duration: Double) = now - kotlin.math.ceil(duration * 1e9).toLong()

    fun sample(now: Long) {
        active = false
        if (resetting != Long.MIN_VALUE) {
            val elapsed = (now - resetting).coerceAtLeast(0L) / 1e9
            val progress = LyricsTextEffects.resetSpring.sample(elapsed).toFloat()
            for (i in poses.indices) {
                val p = if (glyphs != null) progress else LyricsTextEffects.liftSpring.sample(elapsed).toFloat()
                poses[i].recover(saved[i], p)
            }
            glow = resetGlow * (1f - progress)
            active = elapsed < maxOf(LyricsTextEffects.resetSpring.duration, LyricsTextEffects.liftSpring.duration)
            return
        }
        if (effect != null && wordStarted != Long.MIN_VALUE) {
            val elapsed = (now - wordStarted).coerceAtLeast(0L) / 1e9
            glyphs?.forEach { it.sample(elapsed) }
            glow = if (group.effects.glow) effect.glow(elapsed) else 0f
            active = elapsed < effect.end
        }
        if (glyphs == null && group.effects.lift) for (i in poses.indices) if (started[i] != Long.MIN_VALUE) {
            val elapsed = (now - started[i]).coerceAtLeast(0L) / 1e9
            val pose = poses[i]
            pose.positionY = pose.baseY + pose.height * 0.5f -
                lift * LyricsTextEffects.liftSpring.sample(elapsed).toFloat()
            if (elapsed < LyricsTextEffects.liftSpring.duration) active = true
        }
    }
}

internal class LyricsTextMotion(row: PreparedRow, density: Float) {
    val words = Array(row.runs.size) { r -> Array(row.runs[r].groups.size) { g -> LyricsWordMotion(row.runs[r].groups[g], row, density) } }
    val frame = mutableLongStateOf(0L)
    var active = false
        private set
    private var revision = -1
    private var selected = false
    private var lastNanos = 0L

    fun update(time: Int, focused: Boolean, revision: Int, now: Long) {
        var changed = false
        if (revision != this.revision || (focused && !selected)) {
            words.forEach { run -> run.forEach { it.clear() } }
            this.revision = revision
            changed = true
        } else if (!focused && selected) {
            words.forEach { run -> run.forEach { it.deselect(now) } }
            changed = true
        }
        selected = focused
        if (focused) words.forEach { run -> run.forEach { if (it.activate(time, now)) changed = true } }
        advance(now, changed)
    }

    fun advance(nanos: Long, force: Boolean = false) {
        val now = maxOf(lastNanos, nanos)
        lastNanos = now
        val wasActive = active
        active = false
        words.forEach { run -> run.forEach { it.sample(now); if (it.active) active = true } }
        if (force || wasActive || active) frame.longValue = now
    }
}

@Composable
internal fun rememberLyricsTextMotion(
    row: PreparedRow, state: RowPlaybackState, playback: LyricsPlaybackState, density: Float, ownerFocused: () -> Boolean,
): LyricsTextMotion {
    val motion = remember(row, density) { LyricsTextMotion(row, density) }
    val focused = rememberUpdatedState(ownerFocused)
    LaunchedEffect(motion, state, playback) {
        snapshotFlow { Triple(state.time.intValue, focused.value(), playback.motionRevision.intValue) }
            .collectLatest {
                withFrameNanos { now ->
                    motion.update(state.time.intValue, focused.value(), playback.motionRevision.intValue, now)
                }
                // One retained-row driver serves every syllable/glyph and finishes even while audio is paused.
                while (motion.active) withFrameNanos { motion.advance(it) }
            }
    }
    return motion
}
