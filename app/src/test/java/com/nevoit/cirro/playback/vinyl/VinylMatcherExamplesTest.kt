package com.nevoit.cirro.playback.vinyl

import com.materialkolor.hct.Hct
import com.materialkolor.score.Score
import org.json.JSONObject
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VinylMatcherExamplesTest {
    // These older fixtures sample only the visible circular labels in the reported screenshots.
    private val labels = mapOf(
        "Gracie Abrams" to mapOf(
            0xFF322307.toInt() to 197, 0xFF574330.toInt() to 497, 0xFFF8F5F3.toInt() to 946, 0xFFF2E987.toInt() to 310,
            0xFFE1CAB2.toInt() to 714, 0xFFDAB390.toInt() to 1252, 0xFFC9A181.toInt() to 1151, 0xFFB68F6F.toInt() to 956,
            0xFFA07C61.toInt() to 790, 0xFF8C6A52.toInt() to 656, 0xFF6E5745.toInt() to 481, 0xFF3D3025.toInt() to 550,
            0xFF2A211A.toInt() to 785, 0xFF1D1610.toInt() to 1127, 0xFF130E0A.toInt() to 1491, 0xFF0D0A08.toInt() to 1766,
        ),
        "boygenius" to mapOf(
            0xFF394446.toInt() to 1364, 0xFF525854.toInt() to 1303, 0xFF534130.toInt() to 673, 0xFF673923.toInt() to 847,
            0xFF747764.toInt() to 679, 0xFFB7A16C.toInt() to 410, 0xFF918B6A.toInt() to 318, 0xFFA67844.toInt() to 827,
            0xFF89653B.toInt() to 652, 0xFF62655D.toInt() to 872, 0xFF46504F.toInt() to 1275, 0xFF6C5237.toInt() to 661,
            0xFF404B4B.toInt() to 1181, 0xFF3C4849.toInt() to 1045, 0xFF7E4229.toInt() to 803, 0xFF46301D.toInt() to 759,
        ),
        "Patrick Watson" to mapOf(
            0xFFD1CBD4.toInt() to 221, 0xFFD9CEB7.toInt() to 1854, 0xFFD4C9B0.toInt() to 2064, 0xFFC6BFBE.toInt() to 509,
            0xFFCBBEAA.toInt() to 902, 0xFFB0ADC0.toInt() to 303, 0xFFB8AFA8.toInt() to 666, 0xFFA19BA2.toInt() to 703,
            0xFF8B8797.toInt() to 607, 0xFF736F85.toInt() to 604, 0xFF5B5671.toInt() to 594, 0xFF443F5E.toInt() to 717,
            0xFF302B4D.toInt() to 792, 0xFF1F1B3C.toInt() to 937, 0xFF120F2C.toInt() to 1192, 0xFF070420.toInt() to 1004,
        ),
        "Oklou" to mapOf(
            0xFF395259.toInt() to 861, 0xFF615443.toInt() to 441, 0xFFF2FCFD.toInt() to 783, 0xFFCBE5EC.toInt() to 857,
            0xFFAECED7.toInt() to 855, 0xFF98B5BD.toInt() to 1152, 0xFFC4AE99.toInt() to 408, 0xFFA6907B.toInt() to 544,
            0xFF7D9CA5.toInt() to 906, 0xFF63848F.toInt() to 1046, 0xFF82715F.toInt() to 537, 0xFF4F6B73.toInt() to 1036,
            0xFF3F3729.toInt() to 502, 0xFF23373E.toInt() to 814, 0xFF1C2220.toInt() to 1214, 0xFF12120C.toInt() to 1713,
        ),
        "Beyond" to mapOf(
            0xFF383234.toInt() to 369, 0xFFF0F4F4.toInt() to 448, 0xFFCFD9E8.toInt() to 748, 0xFFAFBBD3.toInt() to 796,
            0xFFF4E28C.toInt() to 339, 0xFF97A2BA.toInt() to 752, 0xFF4E4E57.toInt() to 271, 0xFF090D0E.toInt() to 4972,
            0xFF0B0C0B.toInt() to 2600, 0xFFB4875A.toInt() to 253, 0xFFD9BA73.toInt() to 331, 0xFF7F899F.toInt() to 632,
            0xFF0C0C0E.toInt() to 7624, 0xFF696F7D.toInt() to 374, 0xFF825D41.toInt() to 184, 0xFF20191C.toInt() to 669,
        ),
    )

    private fun records(): List<VinylRecord> {
        val directory = File("src/main/assets/vinyl").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/vinyl")
        return parseVinylCatalog(File(directory, "catalog.json").readText(Charsets.UTF_8))
    }

    private fun fullCover(name: String): Map<Int, Int> {
        val json = checkNotNull(javaClass.getResourceAsStream("/vinyl/full-cover-palettes.json"))
            .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        val colors = json.getJSONObject(name).getJSONArray("colors")
        return (0 until colors.length()).associate { index ->
            val color = colors.getJSONArray(index)
            color.getInt(0) to color.getInt(1)
        }
    }

    @Test
    fun completeBoygeniusCoverKeepsItsMutedBlueGreenRatherThanVividGreen() {
        val colors = fullCover("boygenius")
        val primary = Score.score(colors, fallbackColorArgb = null).first()
        val record = VinylMatcher.match(colors, records(), primary)!!.record
        assertTrue(record.file, !record.monochrome)
        assertTrue(record.file, record.primaryColor.hct.hue in 185.0..220.0)
        assertTrue(record.file, record.primaryColor.hct.chroma < 18.0)
    }

    @Test
    fun dijonBabySelectsMonochromeMaterialAndSkipsAllColorAdjustments() {
        val colors = fullCover("dijon-baby")
        val tone = colors.entries.sumOf { Hct.fromInt(it.key).tone * it.value } / colors.values.sum()
        val primary = Hct.from(0.0, 0.0, tone).toInt()
        val match = VinylMatcher.match(colors, records(), primary)!!
        assertTrue(match.record.file, match.record.monochrome)
        assertEquals(VinylAdjustment(0f, 0f, 0f), match.adjustment)
    }

    @Test
    fun completeIctCoverSelectsThePreferredUndertowMarble() {
        val colors = fullCover("ict")
        val primary = Score.score(colors, fallbackColorArgb = null).first()
        val records = records()
        val match = VinylMatcher.match(colors, records, primary)!!
        assertEquals("undertow-marble.webp", match.record.file)
        val reversed = VinylMatcher.match(colors.entries.reversed().associate { it.toPair() }, records.reversed(), primary)!!
        assertEquals(match.record.file, reversed.record.file)
        assertEquals(match.adjustment, reversed.adjustment)
    }

    @Test
    fun completeGracieCoversSelectLightSkinTonesWithoutPurpleBlocks() {
        for (name in listOf("gracie", "gracie-deluxe")) {
            val colors = fullCover(name)
            val primary = Score.score(colors, fallbackColorArgb = null).first()
            val record = VinylMatcher.match(colors, records(), primary)!!.record
            assertTrue(record.file, record.primaryColor.hct.tone in 60.0..85.0)
            assertTrue(record.file, record.colors.all { it.hct.chroma < 8.0 || it.hct.hue in 25.0..85.0 })
        }
    }

    @Test
    fun completeFaithlessCoverSelectsWarmMarbleWithoutPurpleBlocks() {
        val colors = fullCover("faithless")
        val primary = Score.score(colors, fallbackColorArgb = null).first()
        val record = VinylMatcher.match(colors, records(), primary)!!.record
        assertTrue(record.file, record.primaryColor.hct.tone in 60.0..90.0)
        assertTrue(record.file, record.colors.all { it.hct.chroma < 8.0 || it.hct.hue in 25.0..105.0 })
    }

    @Test
    fun mutedCoverColorsKeepTheirHueInsteadOfRepeatedlySelectingGray() {
        val records = records()
        for ((name, palette) in labels.filterKeys { it != "Beyond" }) {
            val primary = Score.score(palette, fallbackColorArgb = null).first()
            val selected = VinylMatcher.match(palette, records, primary)!!.record
            val hueDifference = abs((selected.primaryColor.hct.hue - Hct.fromInt(primary).hue + 540.0) % 360.0 - 180.0)
            assertTrue("$name selected ${selected.file}", hueDifference < 35.0 && selected.primaryColor.hct.chroma >= 8.0)
        }
    }

    @Test
    fun blackMetallicCoverKeepsItsBlackBodyDespiteAColoredSeed() {
        val palette = labels.getValue("Beyond")
        val primary = Score.score(palette, fallbackColorArgb = null).first()
        val selected = VinylMatcher.match(palette, records(), primary)!!.record
        assertTrue(selected.file, selected.primaryColor.hct.tone < 15.0 && selected.primaryColor.hct.chroma < 8.0)
    }

    @Test
    fun blinkTwicesMutedGreenAndBrownPalettePrefersGreenAndRemainsDeterministic() {
        val palette = mapOf(
            0xFFE2E4DE.toInt() to 839, 0xFFDEE0D9.toInt() to 795, 0xFF0F101F.toInt() to 783, 0xFFE5E7E0.toInt() to 679,
            0xFF4B2428.toInt() to 666, 0xFFD9D9CF.toInt() to 621, 0xFF61322F.toInt() to 618, 0xFFCCD3C8.toInt() to 573,
            0xFF1E1620.toInt() to 516, 0xFF361C24.toInt() to 477, 0xFF75463D.toInt() to 474, 0xFFBFC8BA.toInt() to 374,
            0xFFAFA496.toInt() to 362, 0xFF886053.toInt() to 312, 0xFF9C7F71.toInt() to 291, 0xFFDEC0B0.toInt() to 269,
        )
        val records = records()
        val primary = Score.score(palette, fallbackColorArgb = null).first()
        val match = VinylMatcher.match(palette, records, primary)!!
        assertTrue(match.record.file, match.record.primaryColor.hct.hue in 115.0..180.0 && match.record.primaryColor.hct.chroma >= 8.0)
        val reversed = VinylMatcher.match(palette.entries.reversed().associate { it.toPair() }, records.reversed(), primary)!!
        assertEquals(match.record.file, reversed.record.file)
        assertEquals(match.adjustment, reversed.adjustment)
    }
}
