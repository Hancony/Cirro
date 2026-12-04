package com.nevoit.cirro.ui

import android.icu.text.BreakIterator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.core.modifier.marquee
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExplicitTextTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var result: TextLayoutResult

    @Test
    fun centeredWrapContentAlbumTitleDoesNotTruncateWhenItFits() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(312.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ExplicitText(
                        text = "SAWAYAMA",
                        explicit = true,
                        style = MaterialTheme.type.title4Emphasized,
                        lineHeight = 26.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        onTextLayout = { result = it },
                    )
                }
            }
        }
        compose.runOnIdle {
            assertEquals("SAWAYAMA\u00A0\uFFFC", result.layoutInput.text.text)
            assertEquals(1, result.lineCount)
            assertFalse(result.hasVisualOverflow)
            assertTrue(result.placeholderRects.single() != null)
        }
    }

    @Test
    fun singleLineAlbumTitleCanKeepPartOfTheWordAfterTheOriginalWrapBoundary() {
        compose.setContent {
            MaterialTheme {
                ExplicitText(
                    text = "Red Wine Supernova - Single",
                    explicit = true,
                    style = MaterialTheme.type.subHeadline,
                    maxLines = 1,
                    modifier = Modifier.width(144.dp),
                    onTextLayout = { result = it },
                )
            }
        }
        compose.runOnIdle {
            val displayed = result.layoutInput.text.text
            assertTrue("The next word must be considered: $displayed", displayed.startsWith("Red Wine S"))
            assertTrue(displayed.endsWith("…\u00A0\uFFFC"))
            assertFalse(result.hasVisualOverflow)
            assertTrue(result.placeholderRects.single() != null)
        }
    }

    @Test
    fun singleLineTruncationKeepsAPaintedBadgeAndTheFullAccessibleTitle() {
        val title = "A very long song title that cannot fit on one line"
        showTitle(title, width = 120.dp, maxLines = 1)
        compose.runOnIdle {
            assertEquals(1, result.lineCount)
            assertTrue(result.layoutInput.text.text.endsWith("…\u00A0\uFFFC"))
            assertBadgeOnLastLine()
        }
        compose.onNodeWithTag("title").assertTextEquals(title)
        val pixels = compose.onNodeWithTag("title").captureToImage().toPixelMap()
        val badge = result.placeholderRects.single()!!
        assertTrue(
            (badge.top.toInt() until badge.bottom.toInt()).any { y ->
                (badge.left.toInt() until badge.right.toInt()).any { x ->
                    pixels[x, y].red < 0.75f
                }
            },
        )
    }

    @Test
    fun multilineTruncationKeepsTheBadgeOnTheSecondLine() {
        showTitle("这是一张名字很长很长的专辑，最后一行必须留下标记。".repeat(4), 140.dp, 2)
        compose.runOnIdle {
            assertEquals(2, result.lineCount)
            assertTrue(result.layoutInput.text.text.endsWith("…\u00A0\uFFFC"))
            assertBadgeOnLastLine()
        }
    }

    @Test
    fun shortFinalLineKeepsItsTextAndBadgeTogether() {
        val title = "First line\nLast"
        showTitle(title, 200.dp, 3)
        compose.runOnIdle {
            assertEquals(2, result.lineCount)
            assertEquals("$title\u00A0\uFFFC", result.layoutInput.text.text)
            assertBadgeOnLastLine()
        }
    }

    @Test
    fun truncationPreservesEmojiAndCombiningCharacters() {
        val title = "👨‍👩‍👧‍👦e\u0301🇨🇳".repeat(12)
        showTitle(title, 120.dp, 1)
        compose.runOnIdle {
            val prefix = result.layoutInput.text.text.removeSuffix("…\u00A0\uFFFC")
            assertTrue(prefix.isNotEmpty())
            assertTrue(BreakIterator.getCharacterInstance().apply { setText(title) }.isBoundary(prefix.length))
            assertBadgeOnLastLine()
        }
    }

    @Test
    fun rightToLeftTitleKeepsTheBadgeInsideTheLastLine() {
        showTitle("أغنية طويلة جدًا لاختبار موضع العلامة في نهاية العنوان".repeat(3), 140.dp, 2)
        compose.runOnIdle { assertBadgeOnLastLine() }
    }

    @Test
    fun narrowSpaceRetainsTheBadgeEvenWhenTheEllipsisCannotFit() {
        showTitle("Long title", 10.dp, 1)
        compose.runOnIdle {
            assertEquals("\uFFFC", result.layoutInput.text.text)
            assertBadgeOnLastLine()
        }
    }

    @Test
    fun largeFontStillReservesTheBadgeOnTheLastLine() {
        showTitle("长标题在大字体下仍然保留最后的标记。".repeat(5), 140.dp, 2, fontScale = 1.8f)
        compose.runOnIdle {
            assertEquals(2, result.lineCount)
            assertBadgeOnLastLine()
        }
    }

    @Test
    fun resizingRestoresTheFullTitle() {
        val width = mutableStateOf(80.dp)
        val title = "A song title"
        compose.setContent {
            MaterialTheme {
                ExplicitText(
                    text = title,
                    explicit = true,
                    modifier = Modifier.width(width.value),
                    maxLines = 1,
                    onTextLayout = { result = it },
                )
            }
        }
        compose.runOnIdle {
            assertTrue(result.layoutInput.text.text.contains('…'))
            width.value = 280.dp
        }
        compose.runOnIdle {
            assertEquals("$title\u00A0\uFFFC", result.layoutInput.text.text)
            assertBadgeOnLastLine()
        }
    }

    @Test
    fun repeatedTruncationAfterResizingKeepsWhitespaceAndEmojiBoundariesStable() {
        val width = mutableStateOf(120.dp)
        val title = "Red Wine     Supernova 👨‍👩‍👧‍👦 Cafe\u0301 ".repeat(4)
        compose.setContent {
            MaterialTheme {
                ExplicitText(
                    text = title,
                    explicit = true,
                    modifier = Modifier.width(width.value),
                    maxLines = 1,
                    onTextLayout = { result = it },
                )
            }
        }
        val observed = mutableMapOf<Int, String>()
        for (dpWidth in listOf(120, 200, 80, 200, 120)) {
            compose.runOnIdle { width.value = dpWidth.dp }
            compose.runOnIdle {
                val displayed = result.layoutInput.text.text
                assertTrue(displayed.endsWith("…\u00A0\uFFFC"))
                val prefix = displayed.removeSuffix("…\u00A0\uFFFC")
                assertTrue(title.startsWith(prefix))
                assertTrue(BreakIterator.getCharacterInstance().apply { setText(title) }.isBoundary(prefix.length))
                val previous = observed.put(dpWidth, displayed)
                if (previous != null) assertEquals(previous, displayed)
                assertBadgeOnLastLine()
            }
        }
    }

    @Test
    fun changingTitlesInitializesBoundariesFromEachCurrentTitle() {
        val title = mutableStateOf("")
        compose.setContent {
            MaterialTheme {
                ExplicitText(
                    text = title.value,
                    explicit = true,
                    modifier = Modifier.width(80.dp),
                    maxLines = 1,
                    onTextLayout = { result = it },
                )
            }
        }
        for (value in listOf(
            "Red Wine Supernova - Single",
            "Long title with 👨‍👩‍👧‍👦 and Cafe\u0301",
            "SAWAYAMA",
            "Red Wine Supernova - Single",
        )) {
            compose.runOnIdle { title.value = value }
            compose.runOnIdle {
                val displayed = result.layoutInput.text.text
                assertTrue(displayed.endsWith("\u00A0\uFFFC"))
                val prefix = displayed.removeSuffix("\u00A0\uFFFC").removeSuffix("…")
                assertTrue(value.startsWith(prefix))
                assertTrue(BreakIterator.getCharacterInstance().apply { setText(value) }.isBoundary(prefix.length))
                assertBadgeOnLastLine()
            }
        }
    }

    @Test
    fun changingOnlyTheColorReusesTheFittedParagraph() {
        val color = mutableStateOf(Color.Black)
        compose.setContent {
            MaterialTheme {
                ExplicitText(
                    text = "A long title that needs truncation before its badge",
                    explicit = true,
                    color = color.value,
                    modifier = Modifier.width(120.dp),
                    maxLines = 1,
                    onTextLayout = { result = it },
                )
            }
        }
        val original = compose.runOnIdle { result.multiParagraph }
        compose.runOnIdle { color.value = Color.Red }
        compose.runOnIdle { assertSame(original, result.multiParagraph) }
    }

    @Test
    fun emptyTitleStillShowsTheBadge() {
        showTitle("", 120.dp, 1)
        compose.runOnIdle {
            assertEquals("\uFFFC", result.layoutInput.text.text)
            assertBadgeOnLastLine()
        }
    }

    @Test
    fun badgeUsesItsOwnColorWithoutChangingTheTitle() {
        showTitle("Title", 160.dp, 1, explicitColor = Color.Blue)
        compose.waitForIdle()
        val pixels = compose.onNodeWithTag("title").captureToImage().toPixelMap()
        val badge = result.placeholderRects.single()!!
        assertTrue((badge.top.toInt() until badge.bottom.toInt()).any { y ->
            (badge.left.toInt() until badge.right.toInt()).any { x ->
                pixels[x, y].blue > 0.8f && pixels[x, y].red < 0.2f
            }
        })
        assertTrue((0 until pixels.height).any { y ->
            (0 until badge.left.toInt()).any { x -> pixels[x, y].red < 0.1f && pixels[x, y].blue < 0.1f }
        })
    }

    @Test
    fun missingBadgeColorUsesContentAtFiftyPercentOpacity() {
        showTitle("Title", 160.dp, 1)
        compose.waitForIdle()
        val pixels = compose.onNodeWithTag("title").captureToImage().toPixelMap()
        val badge = result.placeholderRects.single()!!
        val darkest = (badge.top.toInt() until badge.bottom.toInt()).minOf { y ->
            (badge.left.toInt() until badge.right.toInt()).minOf { x -> pixels[x, y].red }
        }
        assertTrue(darkest in 0.45f..0.55f)
    }

    @Test
    fun marqueeScrollsTheBadgeTogetherWithTheFullTitle() {
        compose.mainClock.autoAdvance = false
        val title = "A song title that scrolls with its badge"
        compose.setContent {
            MaterialTheme(darkTheme = false) {
                ExplicitText(
                    text = title,
                    explicit = true,
                    color = Color.Black,
                    explicitColor = Color.Blue,
                    modifier = Modifier.width(140.dp).background(Color.White).testTag("title")
                        .marquee(
                            initialDelayMillis = 0, velocity = 100.dp,
                            accelerate = 0.dp, decelerate = 0.dp, fade = false,
                            spacing = 24.dp,
                        ),
                    style = TextStyle(fontSize = 16.sp, lineHeight = 20.sp),
                    maxLines = 1,
                    onTextLayout = { result = it },
                )
            }
        }
        compose.mainClock.advanceTimeByFrame()
        val before = compose.onNodeWithTag("title").captureToImage().toPixelMap()
        fun bluePixels(pixels: androidx.compose.ui.graphics.PixelMap): Set<Pair<Int, Int>> = buildSet {
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                if (pixels[x, y].blue > 0.8f && pixels[x, y].red < 0.2f) add(x to y)
            }
        }
        assertTrue("The trailing badge starts outside the viewport", bluePixels(before).isEmpty())
        var firstVisibleBadge: Set<Pair<Int, Int>>? = null
        var moved = false
        for (step in 1..60) {
            compose.mainClock.advanceTimeBy(100)
            val pixels = compose.onNodeWithTag("title").captureToImage().toPixelMap()
            val badge = bluePixels(pixels)
            if (badge.isNotEmpty()) {
                val first = firstVisibleBadge
                if (first == null) firstVisibleBadge = badge
                else if (first != badge) {
                    moved = true
                    break
                }
            }
        }
        assertTrue("The badge must scroll through the viewport", moved)
        assertEquals("$title\u00A0\uFFFC", result.layoutInput.text.text)
        assertTrue(result.size.width > before.width)
    }

    @Test
    fun marqueeKeepsTheBadgeNextToAShortTitle() {
        compose.setContent {
            MaterialTheme(darkTheme = false) {
                ExplicitText(
                    text = "Hi", explicit = true, color = Color.Black, explicitColor = Color.Blue,
                    modifier = Modifier.width(200.dp).background(Color.White).testTag("title").marquee(),
                    maxLines = 1,
                )
            }
        }
        val pixels = compose.onNodeWithTag("title").captureToImage().toPixelMap()
        val bluePositions = buildList {
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                if (pixels[x, y].blue > 0.8f && pixels[x, y].red < 0.2f) add(x)
            }
        }
        assertTrue(bluePositions.isNotEmpty())
        assertTrue(bluePositions.max() < pixels.width / 2)
    }

    @Test
    fun unmarkedTitleUsesTheOriginalTextWithoutAPlaceholder() {
        val title = "A very long ordinary title without an explicit badge"
        showTitle(title, 120.dp, 1, explicit = false)
        compose.runOnIdle {
            assertEquals(title, result.layoutInput.text.text)
            assertTrue(result.placeholderRects.isEmpty())
            assertTrue(result.isLineEllipsized(0))
        }
    }

    private fun showTitle(
        title: String,
        width: Dp,
        maxLines: Int,
        fontScale: Float = 1f,
        explicit: Boolean = true,
        explicitColor: Color = Color.Unspecified,
    ) {
        compose.setContent {
            MaterialTheme(darkTheme = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    ExplicitText(
                        text = title,
                        explicit = explicit,
                        explicitColor = explicitColor,
                        modifier = Modifier.width(width).background(Color.White).testTag("title"),
                        color = Color.Black,
                        style = TextStyle(fontSize = 16.sp, lineHeight = 20.sp),
                        maxLines = maxLines,
                        onTextLayout = { result = it },
                    )
                }
            }
        }
    }

    private fun assertBadgeOnLastLine() {
        val badge = requireNotNull(result.placeholderRects.single())
        val lastLine = result.lineCount - 1
        assertFalse(result.hasVisualOverflow)
        assertTrue(badge.left >= 0f && badge.right <= result.size.width)
        assertTrue(badge.top >= result.getLineTop(lastLine))
        assertTrue(badge.bottom <= result.getLineBottom(lastLine))
    }
}
