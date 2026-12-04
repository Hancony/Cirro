package com.nevoit.cirro.playback.vinyl

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

class VinylMatcherTest {
    @Test
    fun whiteCoversCanSelectAWhiteDominatedMonochromeRecord() {
        val colors = mapOf(0xFFF3F3F3.toInt() to 80, 0xFF333333.toInt() to 20)
        val match = VinylMatcher.match(colors, bundledRecords(), primaryColor = 0xFFF3F3F3.toInt())!!
        assertEquals("white-cobweb.webp", match.record.file)
        assertTrue(match.record.monochrome)
        assertTrue(match.record.primaryColor.hct.tone > 70.0)
    }

    private val red = 0xFFD33646.toInt()
    private val blue = 0xFF3355CC.toInt()
    private val green = 0xFF228855.toInt()
    private val black = 0xFF161616.toInt()
    private val white = 0xFFE8E8E8.toInt()

    private fun record(file: String, first: Int, second: Int) = VinylRecord(
        file, listOf(VinylColor(first, 60), VinylColor(second, 40)),
    )

    @Test
    fun redHueWrapsThroughZeroRatherThanCrossingTheColorWheel() {
        val start = Hct.from(359.0, 45.0, 50.0)
        val adjacent = Hct.from(1.0, 45.0, 50.0)
        val opposite = Hct.from(180.0, 45.0, 50.0)
        assertTrue(hctDistanceSquared(start, adjacent) < hctDistanceSquared(start, opposite) * 0.01)
    }

    @Test
    fun secondaryCoverColorChangesTheSelectedRecord() {
        val redGreen = record("a-red-green.webp", red, green)
        val redBlue = record("z-red-blue.webp", red, blue)
        assertEquals(
            redBlue.file,
            VinylMatcher.match(mapOf(red to 60, blue to 40), listOf(redGreen, redBlue))!!.record.file,
        )
        assertEquals(
            redGreen.file,
            VinylMatcher.match(mapOf(red to 60, green to 40), listOf(redBlue, redGreen))!!.record.file,
        )
    }

    @Test
    fun neutralCoverSelectsANeutralTexture() {
        val neutral = record("neutral.webp", black, white)
        val saturated = record("colored.webp", red, blue)
        assertEquals(neutral.file, VinylMatcher.match(mapOf(black to 60, white to 40), listOf(saturated, neutral))!!.record.file)
    }

    @Test
    fun dominantAreaDistinguishesRecordsWithTheSameColors() {
        val dark = VinylRecord("a-dark.webp", listOf(VinylColor(black, 90), VinylColor(white, 10)))
        val light = VinylRecord("z-light.webp", listOf(VinylColor(black, 10), VinylColor(white, 90)))
        assertEquals(light.file, VinylMatcher.match(mapOf(black to 10, white to 90), listOf(dark, light))!!.record.file)
        assertEquals(dark.file, VinylMatcher.match(mapOf(black to 90, white to 10), listOf(light, dark))!!.record.file)
    }

    @Test
    fun smallColoredAccentsCannotReplaceABlackBody() {
        val dark = VinylRecord("a-dark.webp", listOf(VinylColor(black, 95), VinylColor(blue, 5)))
        val blueBody = VinylRecord("z-blue.webp", listOf(VinylColor(black, 5), VinylColor(blue, 95)))
        assertEquals(blueBody.file, VinylMatcher.match(mapOf(black to 5, blue to 95), listOf(dark, blueBody))!!.record.file)
        assertEquals(dark.file, VinylMatcher.match(mapOf(black to 95, blue to 5), listOf(blueBody, dark), primaryColor = blue)!!.record.file)
    }

    @Test
    fun primarySeedSeparatesOtherwiseBalancedPalettes() {
        val redBody = VinylRecord("a-red.webp", listOf(VinylColor(red, 60), VinylColor(blue, 40)))
        val blueBody = VinylRecord("z-blue.webp", listOf(VinylColor(blue, 60), VinylColor(red, 40)))
        val colors = mapOf(red to 50, blue to 50)
        assertEquals(blueBody.file, VinylMatcher.match(colors, listOf(redBody, blueBody), primaryColor = blue)!!.record.file)
        assertEquals(redBody.file, VinylMatcher.match(colors, listOf(blueBody, redBody), primaryColor = red)!!.record.file)
    }

    @Test
    fun mutedGreenAndSkinPairPrefersThePrimaryHueInsteadOfCopyingThePair() {
        val sage = Hct.from(145.0, 20.0, 65.0).toInt()
        val skin = Hct.from(45.0, 30.0, 55.0).toInt()
        val mixed = record("mixed.webp", sage, skin)
        val green = record("green.webp", sage, Hct.from(145.0, 20.0, 62.0).toInt())
        assertEquals(green.file, VinylMatcher.match(mapOf(sage to 60, skin to 40), listOf(mixed, green), sage)!!.record.file)
    }

    @Test
    fun aTinySkinAccentDoesNotTriggerTheMutedPairPolicy() {
        val sage = Hct.from(145.0, 20.0, 65.0).toInt()
        val skin = Hct.from(45.0, 30.0, 55.0).toInt()
        val mixed = VinylRecord("mixed.webp", listOf(VinylColor(sage, 95), VinylColor(skin, 5)))
        val green = record("green.webp", sage, Hct.from(145.0, 20.0, 62.0).toInt())
        assertEquals(mixed.file, VinylMatcher.match(mapOf(sage to 95, skin to 5), listOf(mixed, green), sage)!!.record.file)
    }

    @Test
    fun saturatedGreenAndWarmColorsKeepTheirTwoColorMatch() {
        val vivid = Hct.from(145.0, 60.0, 65.0).toInt()
        val warm = Hct.from(45.0, 30.0, 55.0).toInt()
        val mixed = record("mixed.webp", vivid, warm)
        val green = record("green.webp", vivid, Hct.from(145.0, 60.0, 62.0).toInt())
        assertEquals(mixed.file, VinylMatcher.match(mapOf(vivid to 60, warm to 40), listOf(mixed, green), vivid)!!.record.file)
    }

    @Test
    fun aSmallColoredSeedCannotReplaceAMostlyWhiteCover() {
        val neutral = VinylRecord("neutral.webp", listOf(VinylColor(white, 95), VinylColor(red, 5)))
        val colored = VinylRecord("colored.webp", listOf(VinylColor(white, 5), VinylColor(red, 95)))
        assertEquals(neutral.file, VinylMatcher.match(mapOf(white to 95, red to 5), listOf(colored, neutral), red)!!.record.file)
    }

    @Test
    fun neutralColorsPreferMonochromeMaterialOverUnmeasuredColoredConfetti() {
        val records = bundledRecords()
        val record = records.single { it.file == "midnight-confetti.webp" }
        assertTrue(record.primaryColor.hct.tone < 10.0 && record.primaryColor.hct.chroma < 10.0)
        assertTrue(!record.monochrome)
        val colors = record.colors.associate { it.argb to it.population }
        val match = VinylMatcher.match(colors, records, primaryColor = record.primaryColor.argb)!!
        assertTrue(match.record.monochrome)
        assertEquals(VinylAdjustment(0f, 0f, 0f), match.adjustment)
    }

    // Only the circular labels are visible in the reported screenshots; the uncropped covers are unavailable.
    @Test
    fun visibleWarmBlueCoverDoesNotSelectBlackConfetti() {
        val colors = mapOf(
            0xFFC0A27F.toInt() to 815, 0xFF0A0F18.toInt() to 741,
            0xFF0A1724.toInt() to 731, 0xFF707978.toInt() to 714,
            0xFF414E5F.toInt() to 700, 0xFFD6B289.toInt() to 680,
            0xFF13202B.toInt() to 659, 0xFFAD916F.toInt() to 572,
            0xFF4F5D6D.toInt() to 570, 0xFFEBC498.toInt() to 494,
            0xFF1F2D36.toInt() to 475, 0xFF99815F.toInt() to 468,
            0xFF2E3B47.toInt() to 440, 0xFF484B45.toInt() to 389,
            0xFF91928A.toInt() to 329, 0xFF6B6854.toInt() to 295,
        )
        val primary = Score.score(colors, fallbackColorArgb = null).first()
        val match = VinylMatcher.match(colors, bundledRecords(), primaryColor = primary)!!
        println("Visible warm-blue cover: ${match.record.file}")
        assertNotEquals("midnight-confetti.webp", match.record.file)
    }

    @Test
    fun visibleCyanBrownCoverDoesNotSelectBlackConfetti() {
        val colors = mapOf(
            0xFF11110A.toInt() to 1050, 0xFF1D201B.toInt() to 866,
            0xFF5D808C.toInt() to 709, 0xFF47656D.toInt() to 704,
            0xFF96B5BE.toInt() to 698, 0xFFF1FDFE.toInt() to 640,
            0xFF7B9CA6.toInt() to 617, 0xFFCCE6EC.toInt() to 574,
            0xFFADCED7.toInt() to 565, 0xFF304A53.toInt() to 556,
            0xFF1D3037.toInt() to 507, 0xFFA9937E.toInt() to 376,
            0xFF877460.toInt() to 356, 0xFF41382A.toInt() to 321,
            0xFF665544.toInt() to 284, 0xFFC8B39C.toInt() to 249,
        )
        val primary = Score.score(colors, fallbackColorArgb = null).first()
        val match = VinylMatcher.match(colors, bundledRecords(), primaryColor = primary)!!
        println("Visible cyan-brown cover: ${match.record.file}")
        assertNotEquals("midnight-confetti.webp", match.record.file)
    }

    private fun bundledRecords(): List<VinylRecord> {
        val directory = File("src/main/assets/vinyl").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/vinyl")
        return parseVinylCatalog(File(directory, "catalog.json").readText(Charsets.UTF_8))
    }

    @Test
    fun catalogAndHistogramIterationOrderCannotChangeTheResult() {
        val histogram = mapOf(red to 60, blue to 35, white to 5)
        val records = listOf(
            record("red-blue.webp", red, blue),
            record("red-green.webp", red, green),
            record("neutral.webp", black, white),
        )
        val expected = VinylMatcher.match(histogram, records)!!
        repeat(30) { iteration ->
            val random = Random(iteration)
            val actual = VinylMatcher.match(histogram.entries.shuffled(random).associate { it.toPair() }, records.shuffled(random))!!
            assertEquals(expected.record.file, actual.record.file)
            assertEquals(expected.adjustment, actual.adjustment)
        }
    }

    @Test
    fun freshQuantizationOfTheSamePixelsKeepsTheRecordAndAdjustment() {
        val pixels = IntArray(2304) { index ->
            (255 shl 24) or (((index * 37) % 256) shl 16) or
                (((index * 61) % 256) shl 8) or ((index * 13) % 256)
        }
        val records = listOf(
            record("red-blue.webp", red, blue),
            record("red-green.webp", red, green),
            record("neutral.webp", black, white),
        )
        val histogram = QuantizerCelebi.quantize(pixels, 64)
        val expected = VinylMatcher.match(histogram, records, primaryColor = Score.score(histogram, fallbackColorArgb = null).firstOrNull())!!
        repeat(3) {
            val fresh = QuantizerCelebi.quantize(pixels.copyOf(), 64)
            assertEquals(histogram, fresh)
            val actual = VinylMatcher.match(fresh, records, primaryColor = Score.score(fresh, fallbackColorArgb = null).firstOrNull())!!
            assertEquals(expected.record.file, actual.record.file)
            assertEquals(expected.adjustment, actual.adjustment)
        }
    }

    @Test
    fun exactTiesUseTheFilename() {
        val first = record("a.webp", red, blue)
        val last = record("z.webp", red, blue)
        assertEquals(first.file, VinylMatcher.match(mapOf(red to 60, blue to 40), listOf(last, first))!!.record.file)
    }

    @Test
    fun colorCorrectionIsBoundedAndAnExactPaletteIsUnchanged() {
        val record = record("texture.webp", red, blue)
        val exact = VinylMatcher.match(mapOf(red to 60, blue to 40), listOf(record))!!.adjustment
        assertTrue(abs(exact.red) <= 1f && abs(exact.green) <= 1f && abs(exact.blue) <= 1f)
        val distant = VinylMatcher.match(mapOf(white to 95, green to 5), listOf(record))!!.adjustment
        assertTrue(abs(distant.red) <= 10f && abs(distant.green) <= 10f && abs(distant.blue) <= 10f)
    }

    @Test
    fun missingOrSingleColorCoversDoNotInventAnAccentOrCrash() {
        val records = listOf(record("neutral.webp", black, white))
        assertNull(VinylMatcher.match(emptyMap(), records))
        assertNull(VinylMatcher.match(mapOf(red to 0), records))
        assertNull(VinylMatcher.match(mapOf(red to 1), emptyList()))
        assertEquals("neutral.webp", VinylMatcher.match(mapOf(black to 100), records)!!.record.file)
    }
}
