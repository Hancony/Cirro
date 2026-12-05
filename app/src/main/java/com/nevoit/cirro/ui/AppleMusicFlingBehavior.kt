package com.nevoit.cirro.ui

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nevoit.kinetic.layout.FlingVelocityProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sign

/**
 * For a LazyRow with equal-width cards. Use the matching width and spacedBy arrangement
 * on the row's direct items. Attach [AppleMusicFlingBehavior.dragStartModifier] to the row.
 */
@Composable
fun rememberAppleMusicFlingBehavior(
    state: LazyListState,
    itemCount: Int,
    itemWidth: Dp,
    itemSpacing: Dp = 0.dp,
    advanceOnSameTarget: Boolean = true,
    decelerationRate: Double = 0.99,
): AppleMusicFlingBehavior {
    val widths = remember(itemCount, itemWidth) { List(itemCount) { itemWidth } }
    return rememberAppleMusicFlingBehavior(
        state, widths, itemSpacing, advanceOnSameTarget, decelerationRate,
    )
}

/**
 * For a LazyRow with variable-width cards. Supply the width of each direct item in item order.
 * [decelerationRate] is the retained fraction of velocity after one millisecond.
 */
@Composable
fun rememberAppleMusicFlingBehavior(
    state: LazyListState,
    itemWidths: List<Dp>,
    itemSpacing: Dp = 0.dp,
    advanceOnSameTarget: Boolean = true,
    decelerationRate: Double = 0.99,
): AppleMusicFlingBehavior {
    require(decelerationRate > 0 && decelerationRate < 1)
    val density = LocalDensity.current
    val cards = remember(density, itemWidths, itemSpacing) {
        with(density) {
            makeCardGeometry(itemWidths.map { it.roundToPx() }, itemSpacing.roundToPx())
        }
    }
    val fallback = ScrollableDefaults.flingBehavior()
    val behavior = remember(state, cards, advanceOnSameTarget, decelerationRate, fallback) {
        AppleMusicFlingBehavior(state, cards, advanceOnSameTarget, decelerationRate, fallback)
    }
    DisposableEffect(behavior) {
        onDispose { behavior.dispose() }
    }
    return behavior
}

class AppleMusicFlingBehavior internal constructor(
    private val state: LazyListState,
    private val geometry: CardGeometry,
    private val advanceOnSameTarget: Boolean,
    decelerationRate: Double,
    private val fallback: FlingBehavior,
) : FlingBehavior, FlingVelocityProvider {
    private val decayPerSecond = -1000 * ln(decelerationRate)
    private var releasedDrag: DragOrigin? = null
    private var disposed = false

    override var currentFlingVelocity: Float? = null
        private set

    /**
     * Observes the first pointer down before LazyRow consumes drag deltas. It does not
     * consume events. A child in the row can still handle taps and its own gestures.
     */
    val dragStartModifier: Modifier = Modifier.pointerInput(this) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            releasedDrag = null
            val origin = readRow()
            var anyPressed: Boolean
            do {
                anyPressed = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
            } while (anyPressed)

            val end = readRow()
            if (origin != null && end != null && origin.sameLayout(end) && origin.x != end.x) {
                releasedDrag = origin
            }
        }
    }

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val origin = releasedDrag
        releasedDrag = null
        if (disposed) return initialVelocity
        val release = readRow() ?: return with(fallback) { performFling(initialVelocity) }
        if (release.maxX <= 0) return initialVelocity

        val originalX = origin?.takeIf { it.sameLayout(release) }?.x ?: release.x
        val plan = planSnap(
            cards = geometry.cards,
            viewportWidth = release.viewportWidth.toDouble(),
            maxX = release.maxX,
            originalX = originalX,
            releaseX = release.x,
            initialVelocity = initialVelocity,
            decayPerSecond = decayPerSecond,
            advanceOnSameTarget = advanceOnSameTarget,
        )
        try {
            return settleAppleMusicSnap(plan, reportVelocity = { currentFlingVelocity = it }) {
                val info = state.layoutInfo
                !disposed &&
                        info.totalItemsCount == geometry.cards.size &&
                        info.viewportSize.width == release.viewportWidth &&
                        info.beforeContentPadding == release.beforePadding &&
                        info.afterContentPadding == release.afterPadding
            }
        } finally {
            currentFlingVelocity = null
        }
    }

    internal fun dispose() {
        disposed = true
        releasedDrag = null
    }

    private fun readRow(): DragOrigin? {
        val info = state.layoutInfo
        val width = info.viewportSize.width
        val currentCard = geometry.cards.getOrNull(state.firstVisibleItemIndex) ?: return null
        if (width <= 0 ||
            info.totalItemsCount != geometry.cards.size ||
            info.mainAxisItemSpacing != geometry.itemSpacing ||
            info.visibleItemsInfo.isEmpty() ||
            info.visibleItemsInfo.any { geometry.cards.getOrNull(it.index)?.width != it.size.toDouble() }
        ) return null

        val maxX = max(
            0.0,
            geometry.contentWidth + info.beforeContentPadding + info.afterContentPadding - width
        )
        val x = (currentCard.x + state.firstVisibleItemScrollOffset).coerceIn(0.0, maxX)
        return DragOrigin(x, maxX, width, info.beforeContentPadding, info.afterContentPadding)
    }

    private data class DragOrigin(
        val x: Double,
        val maxX: Double,
        val viewportWidth: Int,
        val beforePadding: Int,
        val afterPadding: Int,
    ) {
        fun sameLayout(other: DragOrigin): Boolean =
            viewportWidth == other.viewportWidth &&
                    beforePadding == other.beforePadding && afterPadding == other.afterPadding
    }
}

internal data class CardGeometry(
    val cards: List<SnapCard>,
    val contentWidth: Double,
    val itemSpacing: Int,
)

internal fun makeCardGeometry(widths: List<Int>, itemSpacing: Int): CardGeometry {
    require(itemSpacing >= 0)
    var x = 0.0
    val cards = widths.mapIndexed { index, width ->
        val card = SnapCard(index, x, width.toDouble())
        x += width + itemSpacing.toDouble()
        card
    }
    val contentWidth = if (cards.isEmpty()) 0.0 else x - itemSpacing
    return CardGeometry(cards, contentWidth, itemSpacing)
}

internal fun planSnap(
    cards: List<SnapCard>,
    viewportWidth: Double,
    maxX: Double,
    originalX: Double,
    releaseX: Double,
    initialVelocity: Float,
    decayPerSecond: Double,
    advanceOnSameTarget: Boolean,
): SnapMotion {
    val projection = releaseX + initialVelocity / decayPerSecond
    val target = AppleMusicSnap.resolve(
        cards, viewportWidth, 0.0, maxX, originalX, projection,
        initialVelocity.toDouble(), advanceOnSameTarget,
    ).x
    return SnapMotion(
        delta = target - releaseX,
        initialVelocity = initialVelocity,
        decay = decayPerSecond,
        reachesEdge = projection < 0 || projection > maxX,
    )
}

internal class SnapMotion(
    val delta: Double,
    val initialVelocity: Float,
    private val decay: Double,
    private val reachesEdge: Boolean,
) {
    private val direction = if (delta == 0.0) sign(initialVelocity.toDouble()) else sign(delta)
    private val distance = abs(delta)
    private val speed = (initialVelocity * direction).coerceAtLeast(0.0)
    private val omega = if (reachesEdge || distance == 0.0) decay else max(decay, speed / distance)
    private val coefficient = max(0.0, omega * distance - speed)

    fun distanceAt(time: Double): Double {
        if (reachesEdge) {
            return minOf(distance, (speed / decay) * -expm1(-decay * time))
        }
        if (distance == 0.0) return 0.0
        val remaining = (distance + coefficient * time) * exp(-omega * time)
        return (distance - remaining).coerceIn(0.0, distance)
    }

    fun speedAt(time: Double): Double =
        if (reachesEdge) speed * exp(-decay * time)
        else (speed + omega * coefficient * time) * exp(-omega * time)

    fun done(time: Double, traveled: Double): Boolean =
        traveled >= distance || (!reachesEdge && distance - traveled <= 0.25 && speedAt(time) <= 5)

    fun signed(traveled: Double): Float = (direction * traveled).toFloat()

    fun remainingVelocity(consumed: Double, time: Double, blocked: Boolean): Float {
        val remaining = if (reachesEdge) speed - decay * abs(consumed)
        else if (blocked) speedAt(time) else 0.0
        return signed(remaining.coerceIn(0.0, speed))
    }
}

internal suspend fun ScrollScope.settleAppleMusicSnap(
    motion: SnapMotion,
    reportVelocity: (Float) -> Unit,
    stillValid: () -> Boolean = { true },
): Float {
    val durationScale = currentCoroutineContext()[MotionDurationScale]
    val totalDistance = abs(motion.delta)
    if (totalDistance == 0.0) return motion.remainingVelocity(0.0, 0.0, blocked = false)

    reportVelocity(motion.signed(motion.speedAt(0.0)))
    var frame = withFrameNanos { it }
    var elapsedSeconds = 0.0
    var consumed = 0.0
    while (stillValid()) {
        val scale = durationScale?.scaleFactor ?: 1f
        val instant = scale == 0f
        val traveled = if (instant) totalDistance else motion.distanceAt(elapsedSeconds)
        val done = instant || motion.done(elapsedSeconds, traveled)
        val desired = motion.signed(if (done) totalDistance else traveled).toDouble()
        val step = (desired - consumed).toFloat()
        reportVelocity(motion.signed(motion.speedAt(elapsedSeconds)))
        if (step != 0f) {
            val used = scrollBy(step)
            consumed += used
            if (abs(step - used) > 0.5f) {
                return motion.remainingVelocity(consumed, elapsedSeconds, blocked = true)
            }
        }
        if (done) return motion.remainingVelocity(consumed, elapsedSeconds, blocked = false)

        val nextFrame = withFrameNanos { it }
        elapsedSeconds += (nextFrame - frame) / (1_000_000_000.0 * scale)
        frame = nextFrame
    }
    return 0f
}

/**
 * The single-row, leading-aligned case of SwiftUI view-aligned snapping.
 *
 * Use one length unit throughout. x increases toward subsequent items, including in RTL.
 * Supply frame positions in the same coordinates as the viewport's scroll origin.
 */
data class SnapCard(val id: Int, val x: Double, val width: Double) {
    init {
        require(x.isFinite() && width.isFinite() && width > 0)
    }
}

data class SnapResult(val x: Double, val cardId: Int?)

object AppleMusicSnap {
    /**
     * [proposedX] is the host's projected resting offset, not the offset at finger-up.
     * [originalX] is the original viewport offset captured when the drag began.
     * [logicalVelocity] is positive toward later cards. Only its sign is used here.
     * [advanceOnSameTarget] follows the SwiftUI host role: false for .standard, true otherwise.
     *
     * For a short LazyRow, supply all cards. For a long or sparse layout, supply the
     * target-card window known to your host around the projection and the original target.
     * Returned x is bounded to the host scroll interval. A null id keeps the natural landing.
     */
    fun resolve(
        cards: List<SnapCard>,
        viewportWidth: Double,
        minX: Double,
        maxX: Double,
        originalX: Double,
        proposedX: Double,
        logicalVelocity: Double,
        advanceOnSameTarget: Boolean,
    ): SnapResult {
        require(viewportWidth.isFinite() && viewportWidth > 0)
        require(minX.isFinite() && maxX.isFinite() && minX <= maxX)
        require(originalX.isFinite() && proposedX.isFinite() && logicalVelocity.isFinite())

        val naturalX = proposedX.coerceIn(minX, maxX)
        val natural = SnapResult(naturalX, null)
        if (naturalX <= minX || naturalX >= maxX) return natural

        val eligible = cards.filter { it.width <= viewportWidth * 1.1 }.sortedBy { it.x }
        if (eligible.isEmpty()) return natural

        val first = eligible.first()
        val last = eligible.last()
        if (naturalX < first.x - first.width || naturalX > last.x + 2 * last.width) {
            return natural
        }

        val proposedIndex = closest(eligible, naturalX)
        var selectedIndex = proposedIndex
        if (advanceOnSameTarget && logicalVelocity != 0.0 && proposedIndex == closest(
                eligible,
                originalX
            )
        ) {
            val step = if (logicalVelocity > 0) 1 else -1
            val selectedX = eligible[proposedIndex].x
            var neighbor = proposedIndex + step
            while (neighbor in eligible.indices && eligible[neighbor].x == selectedX) {
                neighbor += step
            }
            if (neighbor in eligible.indices) selectedIndex = neighbor
        }

        val selected = eligible[selectedIndex]
        return SnapResult(selected.x.coerceIn(minX, maxX), selected.id)
    }

    /**
     * Optional Android landing model. [velocityPerSecond] uses the same distance unit as x.
     * [factorPerMillisecond] is the retained fraction of velocity after 1 ms.
     * This models exponential decay to rest; use the host projection when it is available.
     */
    fun projectExponential(
        releaseX: Double,
        velocityPerSecond: Double,
        factorPerMillisecond: Double,
    ): Double {
        require(releaseX.isFinite() && velocityPerSecond.isFinite())
        require(factorPerMillisecond > 0 && factorPerMillisecond < 1)
        return releaseX - velocityPerSecond / (1000 * ln(factorPerMillisecond))
    }

    private fun closest(cards: List<SnapCard>, x: Double): Int {
        var best = 0
        var bestDistance = abs(cards[0].x - x)
        for (index in 1 until cards.size) {
            val distance = abs(cards[index].x - x)
            if (distance < bestDistance) {
                best = index
                bestDistance = distance
            }
        }
        return best
    }
}
