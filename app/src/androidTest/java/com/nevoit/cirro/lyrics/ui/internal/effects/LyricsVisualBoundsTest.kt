package com.nevoit.cirro.lyrics.ui.internal.effects

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nevoit.cirro.lyrics.core.model.SyncedLyrics
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeAlignment
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeLine
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeSyllable
import com.nevoit.cirro.lyrics.ui.internal.playback.LyricsPlaybackState
import com.nevoit.cirro.lyrics.ui.internal.preparation.prepareLyricsInternal
import com.nevoit.cirro.lyrics.ui.internal.rendering.LyricsTextMotion
import com.nevoit.cirro.lyrics.ui.internal.rendering.RowRenderState
import com.nevoit.cirro.lyrics.ui.internal.rendering.rememberLyricsTextMotion
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow
import com.nevoit.cirro.lyrics.ui.preparation.MeasuredLyricsLine
import com.nevoit.cirro.lyrics.ui.profile.LatinProfile
import com.nevoit.cirro.lyrics.ui.profile.HebrewProfile
import com.nevoit.cirro.lyrics.ui.profile.ProfileTextUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LyricsVisualBoundsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun scaledLyricsCanChangeLeadingOccupancyAndRemoveCaptions() {
        var occupied by mutableStateOf(false)
        var visible by mutableStateOf(true)
        var caption by mutableStateOf(true)
        var attached by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val lineHeight = with(LocalDensity.current) { 40.dp.toPx() }
            Box(Modifier.size(240.dp)) {
                if (attached) {
                    Column(Modifier.fillMaxWidth().lyricsVisualLayer(4f * lineHeight, lineHeight) {
                        scaleX = 0.98f
                        scaleY = 0.98f
                        alpha = 0.4f
                    }) {
                        LyricsReveal(
                            visible = visible,
                            animateInitial = true,
                            origin = TransformOrigin(0f, 1f),
                            occupied = { occupied },
                            visualHeight = lineHeight,
                        ) {
                            Box(Modifier.size(40.dp).background(Color.Red))
                        }
                        Column(Modifier.lyricsContentOffset(lineHeight, 2f * lineHeight) {
                            if (occupied) -lineHeight else 0f
                        }) {
                            Box(Modifier.size(40.dp).background(Color.Blue).testTag("main"))
                            LyricsReveal(caption) {
                                Box(Modifier.size(40.dp).background(Color.Green))
                            }
                        }
                    }
                }
            }
        }
        repeat(30) { frame ->
            compose.runOnIdle {
                attached = frame % 7 != 0
                occupied = frame % 2 == 0
                visible = frame % 3 != 0
                caption = frame % 4 != 0
            }
            compose.mainClock.advanceTimeBy(64L)
            compose.waitForIdle()
        }
        compose.runOnIdle {
            attached = true
            occupied = true
            visible = true
            caption = true
        }
        compose.mainClock.advanceTimeBy(2000L)
        compose.onNodeWithTag("main").assertIsDisplayed()
    }

    @Test
    fun collapsedBgvRemainsDrawableOutsideTheOwnersMeasuredHeight() {
        var pixelsPerDp = 1f
        compose.setContent {
            val density = LocalDensity.current
            pixelsPerDp = density.density
            val lineHeight = with(density) { 40.dp.toPx() }
            Box(Modifier.size(160.dp).background(Color.Black).testTag("viewport")) {
                Column(Modifier.fillMaxWidth().lyricsVisualLayer(2f * lineHeight) {
                    compositingStrategy = CompositingStrategy.Offscreen
                    alpha = 0.4f
                }) {
                    Box(Modifier.size(40.dp).background(Color.Blue))
                    LyricsReveal(
                        visible = true,
                        occupied = { false },
                        visualHeight = lineHeight,
                    ) {
                        Box(Modifier.size(40.dp).background(Color.Red))
                    }
                }
            }
        }
        val pixels = compose.onNodeWithTag("viewport").captureToImage().toPixelMap()
        val bgv = pixels[(10f * pixelsPerDp).toInt(), (60f * pixelsPerDp).toInt()]
        assertTrue("The fading BGV must survive zero layout occupancy", bgv.red > 0.2f)
        assertTrue(bgv.blue < 0.01f)
    }

    @Test
    fun sweepUsesOneLinearIntervalForAnEnglishSyllableWithUnevenGlyphWidths() {
        compose.setContent {
            val measurer = rememberTextMeasurer()
            val style = TextStyle(fontSize = 32.sp)
            val lyrics = SyncedLyrics(listOf(KaraokeLine.MainKaraokeLine(
                listOf(KaraokeSyllable("Wi ", 1000, 1400), KaraokeSyllable("  hold", 1600, 3000)),
                null, KaraokeAlignment.Start, 1000, 3000,
            )))
            val row = prepareLyricsInternal(
                lyrics, listOf(LatinProfile), measurer, style, style, style, 1000f, 1f, false,
            ).rows.single()
            val state = RowRenderState(row)
            assertArrayEquals(intArrayOf(1000, 1600), row.sweepStarts)
            assertArrayEquals(intArrayOf(1400, 3000), row.sweepEnds)
            val start = state.sweepCenter(900)
            val end = state.sweepCenter(1300)
            assertEquals(start, state.sweepCenter(899), 0.0001f)
            assertEquals((start + end) / 2f, state.sweepCenter(1100), 0.0001f)
            assertEquals(end, state.sweepCenter(1450), 0.0001f)
            assertEquals(start, state.sweepCenter(1100, selectedAt = 1100), 0f)
            assertEquals((start + end) / 2f, state.sweepCenter(1200, selectedAt = 1100), 0.0001f)
            assertEquals(end, state.sweepCenter(1300, selectedAt = 1100), 0f)

            val finalCenter = state.sweepCenter(2900)
            val liveCenter = state.sweepCenter(1200)
            assertEquals(
                liveCenter + (finalCenter - end) * 0.4f,
                state.sweepCenter(1200, finishAt = 1100, finishProgress = 0.4f),
                0.0001f,
            )
            assertTrue(state.sweepCenter(1200, finishAt = 1100, finishProgress = 1f) < finalCenter)
            assertEquals(finalCenter, state.sweepCenter(1320, finishAt = 1100, finishProgress = 1f), 0f)
            assertEquals(
                (finalCenter + end) / 2f,
                state.sweepCenter(1700, finishAt = 1100, finishProgress = 0.5f),
                0.0001f,
            )
            assertTrue(state.sweepCenter(2100, finishAt = 2000, finishProgress = 0.4f) > state.sweepCenter(2100))

            val lastWord = row.runs.last().groups.last()
            assertTrue(lastWord.effects.glow)
            val layout = lastWord.units.first().text.layout
            val firstLetter = layout.layoutInput.text.text.indexOfFirst { !it.isWhitespace() }
            val firstLetterX = lastWord.staticPosition.x + layout.getBoundingBox(firstLetter).left - lastWord.shapingLeft
            assertTrue(firstLetterX > lastWord.staticPosition.x)
            assertEquals(firstLetterX, end, 0.001f)
            val glowHeight = lastWord.units.maxOf { it.position.y - row.top - row.phoneticHeight + it.text.height }
            val glowPadding = LyricsTextEffects.glowPadding(lastWord.textWidth, glowHeight, 1f)
            val glowRight = lastWord.staticPosition.x + kotlin.math.ceil(lastWord.textWidth) + glowPadding
            assertTrue(finalCenter - row.sweepFadeWidth / 2f >= glowRight - 0.0001f)
            assertTrue(row.bounds.right >= glowRight)
            // The final millisecond travels the same distance as any other millisecond in the syllable.
            assertEquals(
                (finalCenter - end) / 1400f,
                finalCenter - state.sweepCenter(2899),
                0.0001f,
            )
        }
    }

    @Test
    fun rightToLeftSweepCrossesTheGapBeforeTheNextWordStarts() {
        compose.setContent {
            val measurer = rememberTextMeasurer()
            val style = TextStyle(fontSize = 32.sp)
            val lyrics = SyncedLyrics(listOf(KaraokeLine.MainKaraokeLine(
                listOf(
                    KaraokeSyllable("שלום ", 1000, 1400),
                    KaraokeSyllable("כן", 1600, 2200, phonetic = "Long pronunciation label"),
                ),
                null, KaraokeAlignment.Start, 1000, 2200,
            )))
            val row = prepareLyricsInternal(
                lyrics, listOf(HebrewProfile), measurer, style, style, style, 2000f, 1f, true,
            ).rows.single()
            assertTrue(row.rtl)
            assertArrayEquals(intArrayOf(1000, 1600), row.sweepStarts)
            assertArrayEquals(intArrayOf(1400, 2200), row.sweepEnds)
            val groups = row.runs.single().groups
            val first = groups.first().units.first()
            val next = groups.last().units.first { it.text.timing.any { timing -> timing.start == 1600 } }
            val nextEdge = next.position.x + next.text.timing.single().right
            assertTrue(nextEdge < first.position.x)
            val state = RowRenderState(row)
            val expectedCenter = nextEdge + row.sweepFadeWidth * 0.38f
            assertEquals(expectedCenter, state.sweepCenter(1300), 0.001f)
            assertEquals(expectedCenter, state.sweepCenter(1499), 0.001f)
            assertEquals(expectedCenter, state.sweepCenter(1500), 0.001f)
            assertTrue(state.sweepCenter(1800, finishAt = 1700, finishProgress = 0.4f) < state.sweepCenter(1800))
        }
    }

    @Test
    fun textEffectsFinishWhilePausedAndResetAfterDeselectionAndSeeking() {
        val lyrics = SyncedLyrics(listOf(KaraokeLine.MainKaraokeLine(
            listOf(KaraokeSyllable("Hold ", 1000, 3000), KaraokeSyllable("later", 5000, 6000)),
            null, KaraokeAlignment.Start, 1000, 6000,
        )))
        var focused by mutableStateOf(true)
        lateinit var motion: LyricsTextMotion
        lateinit var playback: LyricsPlaybackState
        lateinit var row: PreparedRow
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val measurer = rememberTextMeasurer()
            val prepared = remember(measurer) {
                val style = TextStyle(fontSize = 24.sp)
                prepareLyricsInternal(lyrics, listOf(LatinProfile), measurer, style, style, style,
                    2000f, 1f, false)
            }
            row = prepared.rows.single()
            playback = remember(prepared) { LyricsPlaybackState(prepared).also { it.row(row).time.intValue = 900 } }
            motion = rememberLyricsTextMotion(row, playback.row(row), playback, 1f) { focused }
        }
        compose.mainClock.advanceTimeBy(64)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(800)
        compose.runOnIdle {
            assertTrue(motion.words[0][0].glow > 0f)
            assertTrue(motion.active)
            assertEquals(0f, motion.words[0][1].uniformLift, 0f)
        }
        compose.mainClock.advanceTimeBy(6000)
        compose.runOnIdle {
            assertFalse(motion.active)
            assertEquals(0f, motion.words[0][0].glow, 0f)
            assertEquals(-2f, motion.words[0][0].uniformLift, 0.00001f)
            assertEquals(0f, motion.words[0][1].uniformLift, 0f)
        }
        val settledFrame = motion.frame.longValue
        compose.mainClock.advanceTimeBy(500)
        compose.runOnIdle {
            assertEquals(settledFrame, motion.frame.longValue)
            focused = false
        }
        compose.mainClock.advanceTimeBy(64)
        compose.runOnIdle {
            assertTrue(motion.active)
            assertTrue(motion.words[0][0].uniformLift < 0f)
        }
        compose.mainClock.advanceTimeBy(3000)
        compose.runOnIdle {
            assertFalse(motion.active)
            assertEquals(0f, motion.words[0][0].uniformLift, 0f)
            focused = true
            playback.row(row).time.intValue = 1700
            playback.motionRevision.intValue++
        }
        compose.mainClock.advanceTimeBy(64)
        compose.runOnIdle {
            assertTrue(motion.words[0][0].glow > 0f)
            playback.row(row).time.intValue = 500
            playback.motionRevision.intValue++
        }
        compose.mainClock.advanceTimeBy(64)
        compose.runOnIdle {
            assertFalse(motion.active)
            assertEquals(0f, motion.words[0][0].glow, 0f)
            assertEquals(0f, motion.words[0][0].uniformLift, 0f)
        }
    }

    @Test
    fun englishEmphasisUsesLettersAcrossSourceSyllablesAndRetainsShapedPixels() {
        val syllables = listOf(KaraokeSyllable("ac", 1000, 2000), KaraokeSyllable("tion", 2000, 4000))
        val lyrics = SyncedLyrics(listOf(KaraokeLine.MainKaraokeLine(
            syllables, null, KaraokeAlignment.Start, 1000, 4000,
        )))
        lateinit var letters: List<ProfileTextUnit>
        lateinit var motion: LyricsTextMotion
        compose.setContent {
            val measurer = rememberTextMeasurer()
            remember(measurer) {
                val style = TextStyle(fontSize = 24.sp, fontFamily = FontFamily.Monospace)
                val layout = measurer.measure("action", style, softWrap = false)
                letters = LatinProfile.prepare(MeasuredLyricsLine(layout, syllables), syllables, measurer, style)
                val prepared = prepareLyricsInternal(lyrics, listOf(LatinProfile), measurer,
                    style, style, style, 2000f, 1f, false)
                motion = LyricsTextMotion(prepared.rows.single(), 1f)
            }
        }
        compose.runOnIdle {
            assertEquals(listOf("a", "c", "t", "i", "o", "n"), letters.map {
                val range = requireNotNull(it.sourceRange)
                it.layout.layoutInput.text.text.substring(range.min, range.max)
            })
            assertEquals(listOf(1000, 1000, 2000, 2000, 2000, 2000), letters.map { it.animation.start })
            assertEquals(6, motion.words.single().single().poses.size)
            motion.update(900, true, 0, 1_000_000_000L)
            motion.advance(1_700_000_000L)
            val poses = motion.words.single().single().poses
            assertTrue(poses[0].scale > poses[1].scale)
            assertTrue(poses[1].scale > poses[2].scale)
            assertEquals(1f, poses[3].scale, 0f)

            val layout = letters.first().layout
            val padding = layout.size.height
            val width = layout.size.width + padding * 2
            val height = layout.size.height + padding * 2
            fun raster(sliced: Boolean): IntArray {
                val image = ImageBitmap(width, height)
                CanvasDrawScope().draw(layout.layoutInput.density, LayoutDirection.Ltr, Canvas(image),
                    Size(width.toFloat(), height.toFloat())) {
                    translate(padding.toFloat(), padding.toFloat()) {
                        if (!sliced) drawText(layout, Color.White, topLeft = Offset.Zero)
                        else for (letter in letters) translate(letter.left, 0f) {
                            with(LatinProfile) { draw(letter, Color.White, Shadow.None) }
                        }
                    }
                }
                return IntArray(width * height).also { image.readPixels(it) }
            }
            assertArrayEquals(raster(false), raster(true))
        }
    }
}
