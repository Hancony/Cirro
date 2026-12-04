package com.nevoit.cirro.lyrics.ui.internal.effects

import com.nevoit.cirro.lyrics.ui.composable.lyrics.KaraokeBreathingDotsDefaults
import com.nevoit.cirro.lyrics.ui.composable.list.LyricsScrollChain
import com.nevoit.cirro.lyrics.ui.internal.layout.LyricsLayoutChange
import com.nevoit.cirro.lyrics.ui.internal.layout.LyricsLayoutTransition
import com.nevoit.cirro.lyrics.ui.internal.layout.LyricsScrollChainState
import com.nevoit.cirro.lyrics.ui.internal.layout.LyricsVocalMotion
import com.nevoit.cirro.lyrics.ui.internal.layout.LyricsVocalSpring
import com.nevoit.cirro.lyrics.ui.internal.layout.lyricsPlacementTranslation
import com.nevoit.cirro.lyrics.ui.internal.text.nearestEmptyInkCut
import androidx.compose.animation.core.spring
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreparedBreathingDotsTest {
    @Test
    fun entranceFadesInImmediatelyWhileGrowingFromHalfSize() {
        for (duration in listOf(1000, 10000)) {
            val dots = PreparedBreathingDots(0, duration, KaraokeBreathingDotsDefaults())
            assertEquals(0.5f, dots.scale(0f), 0f)
            assertEquals(0f, dots.alpha(0f), 0f)
            var previousScale = 0.5f
            var previousAlpha = 0f
            for (step in 1..100) {
                val time = dots.enterEnd * step / 100f
                val scale = dots.scale(time)
                val alpha = dots.alpha(time)
                assertTrue(scale > 0.5f && scale >= previousScale && scale <= 1f)
                assertTrue(alpha > 0f)
                assertTrue(alpha >= previousAlpha && alpha <= 1f)
                previousScale = scale
                previousAlpha = alpha
            }
            assertEquals(1f, dots.alpha(dots.enterEnd), 0f)
        }
    }

    @Test
    fun exitFadesOutImmediatelyWhileShrinkingToHalfSize() {
        for (duration in listOf(1000, 10000)) {
            val dots = PreparedBreathingDots(0, duration, KaraokeBreathingDotsDefaults())
            assertEquals(1f, dots.scale(dots.exitStart), 0f)
            assertEquals(1f, dots.alpha(dots.exitStart), 0f)
            var previousScale = 1f
            var previousAlpha = 1f
            for (step in 1..100) {
                val time = dots.exitStart + (dots.duration - dots.exitStart) * step / 100f
                val scale = dots.scale(time)
                val alpha = dots.alpha(time)
                assertTrue(scale >= 0.5f && scale <= previousScale && scale < 1f)
                assertTrue(alpha < 1f)
                assertTrue(alpha <= previousAlpha && alpha >= 0f)
                previousScale = scale
                previousAlpha = alpha
            }
            assertEquals(0.5f, dots.scale(dots.duration), 0f)
            assertEquals(0f, dots.alpha(dots.duration), 0f)
        }
    }
}

class LyricsTextEffectsTest {
    @Test
    fun languageMetadataAndUntaggedScriptsControlLongNoteEmphasis() {
        for (tag in listOf("zh-Hans", "zh_Hant", "ja-JP", "ar", "he")) {
            assertEquals(tag, false, LyricsTextEffects.emphasisLanguageOverride(tag))
        }
        for (tag in listOf(null, "", "und", "mul")) {
            assertEquals(tag, null, LyricsTextEffects.emphasisLanguageOverride(tag))
        }
        assertEquals(true, LyricsTextEffects.emphasisLanguageOverride("ko-KR"))
        for (text in listOf("你", "𠀀", "かな", "カナ", "سلام", "שָׁלוֹם")) {
            assertEquals(text, false, LyricsTextEffects.supportsUntaggedEmphasis(text))
        }
        for (text in listOf("oh!", "사랑", "é")) {
            assertTrue(text, LyricsTextEffects.supportsUntaggedEmphasis(text))
        }
    }

    @Test
    fun ordinaryLiftUsesTheNativeSpringAndCompletionThreshold() {
        val spring = LyricsTextEffects.liftSpring
        assertEquals(100, LyricsTextEffects.HeadstartMillis)
        assertEquals(2f, LyricsTextEffects.LiftPoints, 0f)
        assertEquals(2.343233641202319, spring.duration, 1e-12)
        assertEquals(0.055546852700730454, spring.sample(0.1), 1e-12)
        assertEquals(0.5804631060233795, spring.sample(0.5), 1e-12)
        assertEquals(0.915137936994751, spring.sample(1.0), 1e-12)
        assertEquals(1.0, spring.sample(spring.duration), 0.0)
        assertEquals(0.0, spring.sample(-1.0), 0.0)
    }

    @Test
    fun emphasisUsesOneBasedStaggerAndKeepsTheLastRecoveryTail() {
        val word = LyricsWordEffect(2.0, 4, 1f)
        assertEquals(0.2, word.stagger, 1e-12)
        assertEquals(1.0, word.recoveryDelay, 1e-12)
        assertEquals(1.14, word.scale, 1e-12)
        assertEquals(3.0, word.spring.duration, 1e-12)
        assertEquals(4.8, word.end, 1e-12)
        val first = LyricsGlyphPose(20f, 40f, 25f, 0f)
        val last = LyricsGlyphPose(20f, 40f, 25f, 0f)
        val firstEffect = LyricsGlyphEffect(word, 0, 100f, 40f, first, 2f)
        val lastEffect = LyricsGlyphEffect(word, 3, 100f, 40f, last, 2f)
        firstEffect.sample(0.2)
        assertEquals(25f, first.x, 0f)
        assertEquals(0f, first.y, 0f)
        firstEffect.sample(0.7)
        lastEffect.sample(0.7)
        assertTrue(first.scale > 1f)
        assertEquals(1f, last.scale, 0f)
        lastEffect.sample(word.end)
        assertEquals(25f, last.x, 0f)
        assertEquals(-2f, last.y, 0f)
        assertEquals(0.5f, last.anchorY, 0f)
        assertEquals(1f, last.scale, 0f)
    }

    @Test
    fun glyphGrowthInterpolatesPositionAndAnchorBeforeDerivingTheFrame() {
        // Native frame (25,0,20,40), word (100,40), response 2s, first stagger .2s.
        val pose = LyricsGlyphPose(20f, 40f, 25f, 0f)
        LyricsGlyphEffect(LyricsWordEffect(2.0, 4, 1f), 0, 100f, 40f, pose, 2f).sample(0.7)
        assertEquals(34.185228f, pose.positionX, 0.00001f)
        assertEquals(27.728694f, pose.positionY, 0.00001f)
        assertEquals(0.73279196f, pose.anchorY, 0.000001f)
        assertEquals(1.0651817f, pose.scale, 0.000001f)
        assertEquals(23.53341f, pose.x, 0.00001f)
        assertEquals(-3.493572f, pose.y, 0.00001f)
    }

    @Test
    fun recoveryStartsFromTheGrowingPresentationWithoutAJump() {
        val pose = LyricsGlyphPose(20f, 40f, 25f, 0f)
        val effect = LyricsGlyphEffect(LyricsWordEffect(2.0, 4, 1f), 0, 100f, 40f, pose, 2f)
        effect.sample(1.2 - 1e-8)
        val x = pose.x
        val y = pose.y
        val scale = pose.scale
        effect.sample(1.2 + 1e-8)
        assertEquals(x, pose.x, 0.00001f)
        assertEquals(y, pose.y, 0.00001f)
        assertEquals(scale, pose.scale, 0.000001f)
        val anchorY = pose.anchorY
        effect.sample(1.201)
        assertTrue(pose.anchorY > anchorY)
        effect.sample(1.2)
        val saved = LyricsGlyphPose(20f, 40f, 25f, 0f).also { it.copyFrom(pose) }
        pose.recover(saved, 0f)
        assertEquals(x, pose.x, 0.00001f)
        assertEquals(y, pose.y, 0.00001f)
        pose.recover(saved, 1f)
        assertEquals(25f, pose.x, 0f)
        assertEquals(0f, pose.y, 0f)
        assertEquals(0.5f, pose.anchorY, 0f)
    }

    @Test
    fun glowUsesFixedRadiusAndOverlapsTheRiseAndFallSprings() {
        val word = LyricsWordEffect(2.0, 4, 1f)
        assertEquals(5f, LyricsTextEffects.GlowRadiusPoints, 0f)
        assertEquals(0f, word.glow(0.0), 0f)
        assertEquals(0.18623358f, word.glow(0.5), 0.000001f)
        assertEquals(0.39455962f, word.glow(2.0), 0.000001f)
        assertEquals(word.glow(2.0), word.glow(2.0 + 1e-8), 0.000001f)
        assertTrue(word.glow(2.001) > word.glow(2.0))
        assertTrue(word.glow(2.5) < word.glow(2.0))
        assertEquals(0f, word.glow(word.end), 0f)
        assertEquals(0f, LyricsWordEffect(2.0, 4, 0f).glow(0.5), 0f)
        assertEquals(word.glow(0.5) * 0.5f, LyricsWordEffect(2.0, 4, 0.5f).glow(0.5), 0f)
    }

    @Test
    fun longNotesCapTheSpringResponseAtThreeSeconds() {
        val word = LyricsWordEffect(6.0, 2, 1f)
        assertEquals(0.4, word.stagger, 0.0)
        assertEquals(LyricsEffectSpring.response(3.0).sample(1.0), word.spring.sample(1.0), 0.0)
        assertTrue(word.end >= 2 * word.stagger + word.recoveryDelay + word.spring.duration)
        assertTrue(word.end >= word.seconds + LyricsTextEffects.liftSpring.duration)
    }
}

class LyricsLetterInkCutsTest {
    @Test
    fun aSingleEmptyPixelCanSeparateLettersWithoutAThreeColumnGuard() {
        assertEquals(11f, nearestEmptyInkCut(10.4f, 6f, 16f) { it == 11 }, 0f)
        assertEquals(10f, nearestEmptyInkCut(10.4f, 6f, 16f) { it == 10 }, 0f)
    }

    @Test
    fun choosesTheNearestGapOnEitherSideOfAFractionalAdvance() {
        assertEquals(11f, nearestEmptyInkCut(10.4f, 6f, 16f) { it == 9 || it == 11 }, 0f)
        assertEquals(10f, nearestEmptyInkCut(10.6f, 6f, 16f) { it == 10 || it == 12 }, 0f)
    }

    @Test
    fun overlappingInkStaysTogetherInsteadOfBeingCut() {
        assertTrue(nearestEmptyInkCut(10.4f, 6f, 16f) { false }.isNaN())
    }

    @Test
    fun neverUsesAGapOutsideTheNeighbouringLetterCenters() {
        val visited = mutableListOf<Int>()
        assertTrue(nearestEmptyInkCut(10.4f, 8.1f, 12.9f) {
            visited.add(it)
            it == 8 || it == 13
        }.isNaN())
        assertEquals(setOf(9, 10, 11, 12), visited.toSet())
        assertTrue(nearestEmptyInkCut(10.4f, 10.1f, 10.9f) { error("No pixel inside this interval") }.isNaN())
    }
}

class LyricsVocalGeometryTest {
    @Test
    fun interruptedBgvStartsTheReplacementSpringAtItsVisibleValue() {
        val state = chain()
        state.applyLayoutTransition(plan(0, 60, 60, 0))
        state.advance(0.1f)
        val visible = state.vocalProgress(0)
        state.applyLayoutTransition(plan(60, 0, -60, 0))
        assertEquals(visible, state.vocalProgress(0), 0f)
        state.advance(0.05f)
        assertEquals(visible * 0.5344160513f, state.vocalProgress(0), 0.000001f)
    }

    @Test
    fun bgvAppearanceMatchesQuartzCoreSpringSamplesAndCompletion() {
        // Zero-velocity samples of LyricsXQuartzCoreSpring.sample for the two SBS springs.
        val entrance = listOf(
            0.016f to 0.0036598085f, 0.1f to 0.1109117895f, 0.25f to 0.4400889594f,
            0.5f to 0.8471042599f, 1f to 1.0108013052f, 1.5f to 1.0017202551f,
        )
        val exit = listOf(
            0.016f to 0.9089898074f, 0.05f to 0.5344160513f,
            0.1f to 0.1789744464f, 0.2f to 0.0136009315f,
        )
        for ((selected, samples) in listOf(false to entrance, true to exit)) {
            val state = chain(selected)
            state.applyLayoutTransition(if (selected) plan(60, 0, -60, 0) else plan(0, 60, 60, 0))
            var previous = 0f
            for ((time, expected) in samples) {
                state.advance(time - previous)
                assertEquals("selected=$selected at $time", expected, state.vocalProgress(0), 0.000001f)
                previous = time
            }
            val duration = if (selected) 0.3 else 1.7333835344582027
            state.advance((duration - previous + 0.001).toFloat())
            assertEquals(if (selected) 0f else 1f, state.vocalProgress(0), 0f)
        }
        assertEquals(1.7333835344582027,
            LyricsVocalSpring(LyricsVocalMotion.EnterStiffness, LyricsVocalMotion.EnterDamping).duration, 0.00000001)
    }

    @Test
    fun bgvUsesTheAlignedVerticalCenterForBothAppearanceDirections() {
        // LyricsXLineAlignment.anchor (93c838), shared by the main and background text roots.
        assertEquals(0f, lyricsAlignmentOrigin(false).pivotFractionX, 0f)
        assertEquals(1f, lyricsAlignmentOrigin(true).pivotFractionX, 0f)
        for (rightAligned in listOf(false, true)) {
            val origin = lyricsAlignmentOrigin(rightAligned)
            assertEquals(0.5f, origin.pivotFractionY, 0f)
            for (progress in listOf(0f, 0.25f, 0.75f, 1f)) {
                val scale = LyricsVocalMotion.scale(progress)
                val anchorY = origin.pivotFractionY * 100f
                assertEquals(50f, scale * anchorY + (1f - scale) * anchorY, 0.00001f)
            }
        }
        assertEquals(0.9f, LyricsVocalMotion.scale(0f), 0f)
        assertEquals(1f, LyricsVocalMotion.scale(1f), 0f)
        assertEquals(0.25f, LyricsVocalMotion.alpha(0.25f), 0f)
    }

    @Test
    fun openingAndInterruptingBgvKeepsTheScalePivotOnThePresentedHeight() {
        val chain = chain()
        val scale = 0.98f
        fun pixel(height: Float, mainTop: Float) =
            scale * (mainTop + 20f) + (1f - scale) * height * 0.5f +
                lyricsScaleHeightTranslation(scale, chain.vocalHeightOffset(0))
        val initial = pixel(80f, 0f)
        chain.applyLayoutTransition(plan(0, 160, 160, 0))
        assertEquals(-160f, chain.vocalHeightOffset(0), 0f)
        assertEquals(initial, pixel(240f, 160f + chain.leadingOffset(0)), 0.00001f)
        repeat(10) { chain.advance(0.008f) }
        val before = pixel(240f, 160f + chain.leadingOffset(0))
        val presentedHeight = 240f + chain.vocalHeightOffset(0)
        chain.applyLayoutTransition(plan(160, 0, -160, 0))
        assertEquals(presentedHeight, 80f + chain.vocalHeightOffset(0), 0.00001f)
        assertEquals(before, pixel(80f, chain.leadingOffset(0)), 0.00001f)
        repeat(1000) { chain.advance(0.005f) }
        assertEquals(0f, chain.vocalHeightOffset(0), 0f)
    }

    @Test
    fun breathingSpaceIsExcludedFromTheLyricsScalePivot() {
        val chain = chain()
        chain.applyLayoutTransition(plan(0, 60, 60, -40))
        assertEquals(-60f, chain.vocalHeightOffset(0), 0f)
        repeat(40) {
            assertEquals(chain.leadingOffset(0), chain.vocalHeightOffset(0), 0.00001f)
            chain.advance(0.005f)
        }
        chain.reset(0.0)
        assertEquals(0f, chain.vocalHeightOffset(0), 0f)
    }

    @Test
    fun fractionalPlacementStaysFixedEvenWhenTheLayerUpdatesBeforePlacement() {
        val top = 321.25
        val fixedScroll = 123.0
        val previouslyPlacedY = (top - 120.0).roundToInt()
        for (scroll in listOf(120.01, 120.49, 120.51, 121.99, 124.5)) {
            val springOffset = (scroll - fixedScroll).toFloat()
            val screen = previouslyPlacedY + lyricsPlacementTranslation(top, scroll, previouslyPlacedY, springOffset)
            assertEquals(top - fixedScroll, screen.toDouble(), 0.0001)
        }
    }

    private fun plan(from: Int, to: Int, leading: Int, breathing: Int) = LyricsLayoutTransition(
        listOf(LyricsLayoutChange(0, 80 + from, 80 + to + breathing, from, to, leading, breathing)),
        -1, 0, spring(stiffness = 300f, dampingRatio = 1f),
    )

    private fun chain(selected: Boolean = false) = LyricsScrollChainState().apply {
        configure(2, LyricsScrollChain.of(300f, 0.3f), 0.0, 1000)
        retain(0, 2)
        initializeVocalTargets(intArrayOf(if (selected) 60 else 0, 0))
    }
}
