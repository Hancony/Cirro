package com.nevoit.cirro.lyrics.ui.internal.layout

import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsScrollChain
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/** Physics storage survives lazy item recycling. Only the retained viewport range is advanced. */
internal class LyricsScrollChainState {
    private var settings: LyricsScrollChain? = null
    private var layoutTops = DoubleArray(0)
    private var positions = DoubleArray(0)
    private var velocities = FloatArray(0)
    private var contentOffsets = FloatArray(0)
    private var contentVelocities = FloatArray(0)
    // Dots precede the whole owner; leading vocals precede only its main text. Their shifts can
    // oppose each other in one handoff and must remain independent.
    private var leadingContentOffsets = FloatArray(0)
    private var leadingContentVelocities = FloatArray(0)
    private var vocalHeightOffsets = FloatArray(0)
    private var vocalHeightVelocities = FloatArray(0)
    private var breathingContentOffsets = FloatArray(0)
    private var breathingContentVelocities = FloatArray(0)
    private val contentSpring = LyricsLayoutTransition.DefaultSpring
    private var layoutStiffness = FloatArray(0)
    private var layoutDamping = FloatArray(0)
    private var layoutDelay = FloatArray(0)
    private var layoutScrollTargets = DoubleArray(0)
    private var layoutFollowIndices = IntArray(0)
    private var vocalTargets = BooleanArray(0)
    private var vocalVelocities = FloatArray(0)
    private var vocalElapsed = FloatArray(0)
    private val vocalEnter = LyricsVocalSpring(LyricsVocalMotion.EnterStiffness, LyricsVocalMotion.EnterDamping)
    private val vocalExit = LyricsVocalSpring(LyricsVocalMotion.ExitStiffness, LyricsVocalMotion.ExitDamping)
    private var vocalMoving = BooleanArray(0)
    private var activeVocals = IntArray(0)
    private var vocalListed = BooleanArray(0)
    private var activeVocalCount = 0
    private var geometryActive = false
    private var vocalValues = FloatArray(0)
    private var vocalsInitialized = false
    private var vocalProgress by mutableStateOf(emptyArray<MutableFloatState>())
    private var offsets by mutableStateOf(emptyArray<MutableFloatState>())
    private var leadingOffsets by mutableStateOf(emptyArray<MutableFloatState>())
    private var heightOffsets by mutableStateOf(emptyArray<MutableFloatState>())
    private var breathingOffsets by mutableStateOf(emptyArray<MutableFloatState>())
    private var stiffness = FloatArray(0)
    private var damping = FloatArray(0)
    private var couplingGain = FloatArray(0)
    private var first = 0
    private var end = 0
    private var base = 0.0
    private var limit = 1f
    private var glide = false
    private var focus = 0
    private var followBounceFromIndex = -1
    private val delayedFirstWordExtraBounce = 0f
    private val delayedFirstWordExtraDurationMillis = 150f
    private var delayedFirstWordStiffness = FloatArray(0)
    private var delayedFirstWordDamping = FloatArray(0)
    private var delayedFirstWordCouplingGain = FloatArray(0)
    var active by mutableStateOf(false)
        private set

    fun configure(count: Int, config: LyricsScrollChain?, position: Double, viewport: Int) {
        limit = viewport.coerceAtLeast(1).toFloat()
        if (positions.size == count && settings == config) return
        settings = config
        layoutTops = DoubleArray(count) { Double.NaN }
        positions = DoubleArray(count) { position }
        velocities = FloatArray(count)
        contentOffsets = FloatArray(count)
        contentVelocities = FloatArray(count)
        leadingContentOffsets = FloatArray(count)
        leadingContentVelocities = FloatArray(count)
        vocalHeightOffsets = FloatArray(count)
        vocalHeightVelocities = FloatArray(count)
        breathingContentOffsets = FloatArray(count)
        breathingContentVelocities = FloatArray(count)
        layoutStiffness = FloatArray(count) { contentSpring.stiffness }
        layoutDamping = FloatArray(count) { contentSpring.damping }
        layoutDelay = FloatArray(count)
        layoutScrollTargets = DoubleArray(count) { Double.NaN }
        layoutFollowIndices = IntArray(count) { -1 }
        vocalTargets = BooleanArray(count)
        vocalVelocities = FloatArray(count)
        vocalElapsed = FloatArray(count)
        vocalMoving = BooleanArray(count)
        activeVocals = IntArray(count)
        vocalListed = BooleanArray(count)
        activeVocalCount = 0
        geometryActive = false
        vocalValues = FloatArray(count)
        vocalProgress = Array(count) { mutableFloatStateOf(0f) }
        vocalsInitialized = false
        offsets = Array(count) { mutableFloatStateOf(0f) }
        leadingOffsets = Array(count) { mutableFloatStateOf(0f) }
        heightOffsets = Array(count) { mutableFloatStateOf(0f) }
        breathingOffsets = Array(count) { mutableFloatStateOf(0f) }
        stiffness = FloatArray(count + 1)
        damping = FloatArray(count + 1)
        couplingGain = FloatArray(count + 1)
        delayedFirstWordStiffness = FloatArray(count + 1)
        delayedFirstWordDamping = FloatArray(count + 1)
        delayedFirstWordCouplingGain = FloatArray(count + 1)
        if (config != null)
            for (distance in stiffness.indices) {
                val response =
                    (1f - distance * config.distanceFalloff).coerceIn(config.minResponse, 1f)
                stiffness[distance] = config.stiffness * response
                damping[distance] = config.damping * response.pow(0.3f)
                val frequency = sqrt(stiffness[distance])
                val durationMillis = 2000f * PI.toFloat() / frequency
                val frequencyScale =
                    durationMillis / (durationMillis + delayedFirstWordExtraDurationMillis)
                // Keep each distance's response and damping ratio when extending its period.
                delayedFirstWordStiffness[distance] =
                    stiffness[distance] * frequencyScale * frequencyScale
                val criticalDamping = 2f * frequency
                delayedFirstWordDamping[distance] =
                    (damping[distance] - criticalDamping * delayedFirstWordExtraBounce)
                        .coerceAtLeast(criticalDamping * 0.05f) * frequencyScale
                couplingGain[distance] =
                    impulseGain(stiffness[distance], damping[distance]) * config.coupling
                delayedFirstWordCouplingGain[distance] = impulseGain(
                    delayedFirstWordStiffness[distance], delayedFirstWordDamping[distance],
                ) * config.coupling
            }
        first = 0
        end = 0
        base = position
        active = false
        followBounceFromIndex = -1
    }

    fun retain(from: Int, until: Int) {
        for (i in from until until) if (i < first || i >= end) {
            positions[i] = base
            layoutTops[i] = Double.NaN
            velocities[i] = 0f
            contentOffsets[i] = 0f
            contentVelocities[i] = 0f
            leadingContentOffsets[i] = 0f
            leadingContentVelocities[i] = 0f
            vocalHeightOffsets[i] = 0f
            vocalHeightVelocities[i] = 0f
            breathingContentOffsets[i] = 0f
            breathingContentVelocities[i] = 0f
            layoutDelay[i] = 0f
            layoutScrollTargets[i] = Double.NaN
            layoutFollowIndices[i] = -1
            vocalValues[i] = if (vocalTargets[i]) 1f else 0f
            vocalProgress[i].floatValue = vocalValues[i]
            vocalVelocities[i] = 0f
            vocalMoving[i] = false
            offsets[i].floatValue = 0f
            leadingOffsets[i].floatValue = 0f
            heightOffsets[i].floatValue = 0f
            breathingOffsets[i].floatValue = 0f
        }
        first = from
        end = until
    }

    fun initializeVocalTargets(heights: IntArray) {
        if (vocalsInitialized || heights.size != vocalTargets.size) return
        for (index in heights.indices) {
            vocalTargets[index] = heights[index] > 0
            vocalValues[index] = if (vocalTargets[index]) 1f else 0f
            vocalProgress[index].floatValue = vocalValues[index]
        }
        vocalsInitialized = true
    }

    fun vocalProgress(index: Int): Float = vocalProgress.getOrNull(index)?.floatValue ?: 0f

    fun invalidateVocalTargets() {
        vocalsInitialized = false
        vocalMoving.fill(false)
        vocalVelocities.fill(0f)
        activeVocalCount = 0
        vocalListed.fill(false)
    }

    fun applyLayoutTransition(plan: LyricsLayoutTransition) {
        val changes = plan.changes
        for (change in changes) {
            val index = change.index
            if (index !in vocalTargets.indices) continue
            val selected = change.vocalHeight > 0
            if (vocalTargets[index] != selected) {
                vocalTargets[index] = selected
                vocalElapsed[index] = 0f
                // The SBS animator captures the visible transform/opacity, then creates a new
                // zero-velocity CA spring; the interrupted animation's velocity is not inherited.
                vocalVelocities[index] = 0f
                if (index in first until end) {
                    if (!vocalListed[index]) {
                        activeVocals[activeVocalCount++] = index
                        vocalListed[index] = true
                    }
                    vocalMoving[index] = true
                } else {
                    vocalValues[index] = if (selected) 1f else 0f
                    vocalProgress[index].floatValue = vocalValues[index]
                    vocalVelocities[index] = 0f
                    vocalMoving[index] = false
                }
            }
        }
        // Fold every changed prefix in one pass. Never seed the same geometry delta once per owner.
        var changeIndex = 0
        var prefix = 0
        for (index in first until end) {
            while (changeIndex < changes.size && changes[changeIndex].index < index) {
                prefix += changes[changeIndex++].heightDelta
            }
            val own = changes.getOrNull(changeIndex)?.takeIf { it.index == index }
            if (settings != null && (prefix != 0 || own != null)) {
                contentOffsets[index] -= prefix.toFloat()
                if (layoutTops[index].isFinite()) layoutTops[index] += prefix
                leadingContentOffsets[index] -= own?.leadingDelta?.toFloat() ?: 0f
                if (own != null) vocalHeightOffsets[index] -= own.vocalHeight - own.previousVocalHeight
                breathingContentOffsets[index] -= own?.breathingDelta?.toFloat() ?: 0f
                layoutStiffness[index] = plan.stiffness
                layoutDamping[index] = plan.damping
                layoutScrollTargets[index] = if (plan.stagger) base else Double.NaN
                layoutFollowIndices[index] = plan.followIndex
                val rank = (index - plan.firstVisibleIndex).coerceAtLeast(0)
                layoutDelay[index] = if (plan.stagger)
                    (rank - 1).coerceAtLeast(0) * LyricsLayoutTransition.LineDelaySeconds else 0f
                offsets[index].floatValue = (base - positions[index]).toFloat() + contentOffsets[index]
                leadingOffsets[index].floatValue = leadingContentOffsets[index]
                heightOffsets[index].floatValue = vocalHeightOffsets[index]
                breathingOffsets[index].floatValue = breathingContentOffsets[index]
                active = true
                geometryActive = true
            }
            if (vocalMoving[index]) active = true
        }
    }

    // Chasing the animated base adds a second spring to row placement while leading content uses
    // only one. Share the final destination instead, or opening a BGV makes the main text reverse.
    fun followLayoutTo(position: Double, followIndex: Int) {
        for (index in first until end) if (layoutScrollTargets[index].isFinite()) {
            // A fixed destination belongs to one height-changing handoff. Carrying it to the
            // next lyric bypasses distance/coupling springs until the entire viewport settles.
            // Keep presentation and velocity; only release the old destination constraint.
            layoutScrollTargets[index] =
                if (layoutFollowIndices[index] == followIndex) position else Double.NaN
        }
    }

    /**
     * Records the latest content-space top and optionally preserves the item's current screen
     * coordinate while its measured height changes.
     *
     * During a predicted follow the target scroll already includes the settled heights of the
     * preceding items. Injecting the same top delta into the spring would apply that geometry
     * change twice, so callers can update the cached top without perturbing the spring.
     */
    fun layoutAt(
        index: Int,
        top: Double,
        anchorCorrection: Double,
        preserveScreenPosition: Boolean = true,
    ) {
        val previous = layoutTops[index]
        layoutTops[index] = top
        if (settings == null || !previous.isFinite() || !preserveScreenPosition) return
        val delta = top - previous - anchorCorrection
        if (delta == 0.0) return
        positions[index] += delta
        offsets[index].floatValue = (base - positions[index]).toFloat() + contentOffsets[index]
        active = true
        geometryActive = true
    }

    fun rebase(position: Double) {
        val delta = position - base
        if (delta == 0.0) return
        for (i in first until end) {
            positions[i] += delta
            if (layoutScrollTargets[i].isFinite()) layoutScrollTargets[i] += delta
        }
        base = position
    }

    fun follow(glide: Boolean) {
        this.glide = glide
    }

    fun focusAt(index: Int, bounceIndex: Int = -1) {
        // The preceding line leads; the incoming line springs behind it to open a brief gap.
        focus = if (glide) index else (index - 1).coerceAtLeast(0)
        followBounceFromIndex =
            if (glide || bounceIndex < 0) -1 else (bounceIndex - 1).coerceAtLeast(0)
    }

    fun offset(index: Int): Float = offsets.getOrNull(index)?.floatValue ?: 0f

    fun leadingOffset(index: Int): Float = leadingOffsets.getOrNull(index)?.floatValue ?: 0f

    fun vocalHeightOffset(index: Int): Float = heightOffsets.getOrNull(index)?.floatValue ?: 0f

    fun breathingOffset(index: Int): Float = breathingOffsets.getOrNull(index)?.floatValue ?: 0f

    val retainedCount
        get() = end - first

    fun retentionExtentPx(): Int {
        if (!geometryActive || settings == null) return 0
        var previousBound = 0.0
        var maximum = 0.0
        for (i in first until end) {
            val layoutTarget = layoutScrollTargets[i]
            val planned = layoutTarget.isFinite()
            val distance =
                if (glide) 0 else (i - focus).coerceIn(0, stiffness.lastIndex)
            val extraBounce = !glide && followBounceFromIndex >= 0 && i >= followBounceFromIndex
            val rowStiffness =
                if (extraBounce) delayedFirstWordStiffness[distance] else stiffness[distance]
            val gain =
                if (extraBounce) delayedFirstWordCouplingGain[distance] else couplingGain[distance]
            // Energy bounds the free response; the impulse's absolute integral bounds the
            // neighbour's forcing, including future overshoot when displacement is currently zero.
            val response = if (planned) {
                abs(layoutTarget - base) + amplitude(positions[i] - layoutTarget, velocities[i], layoutStiffness[i])
            } else amplitude(positions[i] - base, velocities[i], rowStiffness) +
                    if (!glide && i > focus && i > first) gain * previousBound else 0.0
            // moveTo/advance bound scroll displacement by the viewport; layout shifts can
            // temporarily exceed it before the next physics step and must remain retained.
            val bound = minOf(response, maxOf(limit.toDouble(), abs(positions[i] - base)))
            previousBound = bound
            maximum = maxOf(
                maximum,
                bound + amplitude(
                    contentOffsets[i].toDouble(),
                    contentVelocities[i],
                    layoutStiffness[i]
                ) +
                        amplitude(
                            leadingContentOffsets[i].toDouble(),
                            leadingContentVelocities[i],
                            layoutStiffness[i]
                        ) +
                        amplitude(
                            breathingContentOffsets[i].toDouble(),
                            breathingContentVelocities[i],
                            layoutStiffness[i]
                        ),
            )
        }
        return ceil(maximum).toInt()
    }

    private fun amplitude(displacement: Double, velocity: Float, stiffness: Float): Double =
        sqrt(displacement * displacement + velocity.toDouble() * velocity / stiffness)

    private fun impulseGain(stiffness: Float, damping: Float): Float {
        val dampedFrequencySquared = stiffness - damping * damping / 4f
        if (dampedFrequencySquared <= 0f) return 1f
        val decay = exp(-PI * damping / (2.0 * sqrt(dampedFrequencySquared.toDouble())))
        return ((1.0 + decay) / (1.0 - decay)).toFloat()
    }

    fun reset(position: Double) {
        base = position
        for (i in first until end) {
            positions[i] = base
            velocities[i] = 0f
            contentOffsets[i] = 0f
            contentVelocities[i] = 0f
            leadingContentOffsets[i] = 0f
            leadingContentVelocities[i] = 0f
            vocalHeightOffsets[i] = 0f
            vocalHeightVelocities[i] = 0f
            breathingContentOffsets[i] = 0f
            breathingContentVelocities[i] = 0f
            layoutDelay[i] = 0f
            layoutScrollTargets[i] = Double.NaN
            layoutFollowIndices[i] = -1
            offsets[i].floatValue = 0f
            leadingOffsets[i].floatValue = 0f
            heightOffsets[i].floatValue = 0f
            breathingOffsets[i].floatValue = 0f
        }
        geometryActive = false
        active = activeVocalCount > 0
    }

    fun moveTo(position: Double, cascade: Boolean) {
        if (!cascade || settings == null) {
            followBounceFromIndex = -1
            reset(position)
            return
        }
        val delta = position - base
        if (delta == 0.0) return
        base = position
        var moving = false
        for (i in first until end) {
            // Historical rows ride the scroll; the leaving row joins the spring for a delayed
            // first word. Existing offsets survive when a trailing row becomes the leader.
            if (!layoutScrollTargets[i].isFinite() && !glide && i <= focus &&
                (followBounceFromIndex < 0 || i < followBounceFromIndex)
            ) positions[i] += delta
            val offset = (base - positions[i]).toFloat().coerceIn(-limit, limit)
            positions[i] = base - offset
            offsets[i].floatValue = offset + contentOffsets[i]
            if (abs(offset) > 0.08f || abs(velocities[i]) > 0.08f ||
                abs(contentOffsets[i]) > 0.08f || abs(contentVelocities[i]) > 0.08f ||
                abs(leadingContentOffsets[i]) > 0.08f || abs(leadingContentVelocities[i]) > 0.08f ||
                abs(vocalHeightOffsets[i]) > 0.08f || abs(vocalHeightVelocities[i]) > 0.08f ||
                abs(breathingContentOffsets[i]) > 0.08f || abs(breathingContentVelocities[i]) > 0.08f
            ) moving = true
        }
        geometryActive = moving
        active = moving || activeVocalCount > 0
    }

    private fun advanceVocals(step: Float) {
        if (activeVocalCount == 0) return
        vocalEnter.prepare(step)
        vocalExit.prepare(step)
        var cursor = 0
        while (cursor < activeVocalCount) {
            val index = activeVocals[cursor]
            if (!vocalMoving[index] || index !in first until end) {
                vocalMoving[index] = false
                vocalListed[index] = false
                activeVocals[cursor] = activeVocals[--activeVocalCount]
                continue
            }
            val target = if (vocalTargets[index]) 1f else 0f
            val spring = if (vocalTargets[index]) vocalEnter else vocalExit
            val displacement = vocalValues[index] - target
            val velocity = vocalVelocities[index]
            vocalValues[index] = target + spring.displacement(displacement, velocity)
            vocalVelocities[index] = spring.velocity(displacement, velocity)
            vocalElapsed[index] += step
            if (vocalElapsed[index] >= spring.duration) {
                vocalValues[index] = target
                vocalProgress[index].floatValue = target
                vocalVelocities[index] = 0f
                vocalMoving[index] = false
                vocalListed[index] = false
                activeVocals[cursor] = activeVocals[--activeVocalCount]
            } else cursor++
        }
    }

    /** Returns whether placement/retention needs updating; vocal-only frames touch drawing layers. */
    fun advance(seconds: Float): Boolean {
        if (!active || seconds <= 0f) return false
        val geometryChanged = geometryActive
        val config = settings
        val dt = seconds.coerceAtMost(0.05f)
        val steps = ceil(dt / (1f / 240f)).toInt().coerceAtLeast(1)
        val step = dt / steps
        advanceVocals(seconds)
        repeat(steps) {
            if (!geometryActive || config == null) return@repeat
            // Reverse traversal reads the previous substep's neighbour without a scratch array.
            for (i in end - 1 downTo first) {
                val layoutTarget = layoutScrollTargets[i]
                val planned = layoutTarget.isFinite()
                val distance =
                    if (glide) 0 else (i - focus).coerceAtLeast(0).coerceAtMost(stiffness.lastIndex)
                val neighbour =
                    if (!glide && i > focus && i > first) positions[i - 1] - base else 0.0
                val target = if (planned) layoutTarget else base + neighbour * config.coupling
                val extraBounce = !glide && followBounceFromIndex >= 0 && i >= followBounceFromIndex
                val rowStiffness =
                    if (planned) layoutStiffness[i]
                    else if (extraBounce) delayedFirstWordStiffness[distance] else stiffness[distance]
                val rowDamping =
                    if (planned) layoutDamping[i]
                    else if (extraBounce) delayedFirstWordDamping[distance] else damping[distance]
                val acceleration =
                    -rowStiffness * (positions[i] - target) -
                            rowDamping * velocities[i]
                if (!planned || layoutDelay[i] <= 0f) {
                    velocities[i] += (acceleration * step).toFloat()
                    positions[i] += velocities[i] * step
                }
                if (layoutDelay[i] > 0f) layoutDelay[i] = (layoutDelay[i] - step).coerceAtLeast(0f) else {
                    val k = layoutStiffness[i]
                    val d = layoutDamping[i]
                    contentVelocities[i] += (-k * contentOffsets[i] - d * contentVelocities[i]) * step
                    contentOffsets[i] += contentVelocities[i] * step
                    leadingContentVelocities[i] += (-k * leadingContentOffsets[i] - d * leadingContentVelocities[i]) * step
                    leadingContentOffsets[i] += leadingContentVelocities[i] * step
                    vocalHeightVelocities[i] += (-k * vocalHeightOffsets[i] - d * vocalHeightVelocities[i]) * step
                    vocalHeightOffsets[i] += vocalHeightVelocities[i] * step
                    breathingContentVelocities[i] += (-k * breathingContentOffsets[i] - d * breathingContentVelocities[i]) * step
                    breathingContentOffsets[i] += breathingContentVelocities[i] * step
                }
                if (abs(positions[i] - base) > limit) {
                    positions[i] =
                        base + (positions[i] - base).coerceIn(-limit.toDouble(), limit.toDouble())
                    velocities[i] = 0f
                }
            }
        }
        var moving = false
        if (geometryActive) for (i in first until end) {
            if (abs(positions[i] - base) > 0.08 || abs(velocities[i]) > 0.08f ||
                abs(contentOffsets[i]) > 0.08f || abs(contentVelocities[i]) > 0.08f ||
                abs(leadingContentOffsets[i]) > 0.08f || abs(leadingContentVelocities[i]) > 0.08f ||
                abs(vocalHeightOffsets[i]) > 0.08f || abs(vocalHeightVelocities[i]) > 0.08f ||
                abs(breathingContentOffsets[i]) > 0.08f || abs(breathingContentVelocities[i]) > 0.08f
            ) moving = true
            offsets[i].floatValue = (base - positions[i]).toFloat() + contentOffsets[i]
            leadingOffsets[i].floatValue = leadingContentOffsets[i]
            heightOffsets[i].floatValue = vocalHeightOffsets[i]
            breathingOffsets[i].floatValue = breathingContentOffsets[i]
        }
        for (cursor in 0 until activeVocalCount) {
            val index = activeVocals[cursor]
            vocalProgress[index].floatValue = vocalValues[index]
        }
        if (geometryActive && !moving) reset(base)
        else active = moving || activeVocalCount > 0
        return geometryChanged
    }
}
