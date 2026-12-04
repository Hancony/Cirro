package com.nevoit.cirro.playback.vinyl

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VinylCatalogTest {
    @Test
    fun everyBundledTextureHasMultipleMeasuredColorsAndAnOriginalPalette() {
        val directory = File("src/main/assets/vinyl").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/vinyl")
        val json = File(directory, "catalog.json").readText(Charsets.UTF_8)
        val catalog = parseVinylCatalog(json)
        assertTrue(catalog.none { it.file == "peacock-teal.webp" })
        assertTrue(catalog.any { it.file == "undertow-marble.webp" })
        val originalRecords = JSONObject(json).getJSONArray("records")
        assertTrue(catalog.isNotEmpty())
        assertEquals(directory.listFiles()!!.filter { it.extension == "webp" }.map { it.name }.toSet(), catalog.map { it.file }.toSet())
        catalog.forEachIndexed { index, record ->
            assertTrue(record.colors.size >= 2)
            assertEquals(record.colors.size, record.colors.map { it.argb }.distinct().size)
            assertTrue(record.colors.all { it.population > 0 && it.argb ushr 24 == 255 })
            assertTrue(originalRecords.getJSONObject(index).getJSONArray("originalColors").length() >= 1)
            val header = File(directory, record.file).inputStream().use { it.readNBytes(12) }
            assertEquals("RIFF", header.copyOfRange(0, 4).toString(Charsets.US_ASCII))
            assertEquals("WEBP", header.copyOfRange(8, 12).toString(Charsets.US_ASCII))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAOneColorTexture() {
        parseVinylCatalog("""{"records":[{"file":"single.webp","colors":[{"argb":-1,"population":1}]}]}""")
    }

    @Test
    fun originalColoredSpecklesPreventAFalseMonochromeClassification() {
        val measured = listOf(VinylColor(0xFF222222.toInt(), 90), VinylColor(0xFF888888.toInt(), 10))
        assertTrue(VinylRecord("gray.webp", measured, listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())).monochrome)
        assertTrue(!VinylRecord("speckled.webp", measured, listOf(0xFF000000.toInt(), 0xFFCC2244.toInt())).monochrome)
    }

    @Test
    fun smokySilverIsColoredWhileBlackSilverMarbleStaysMonochrome() {
        val directory = File("src/main/assets/vinyl").takeIf { it.isDirectory }
            ?: File("app/src/main/assets/vinyl")
        val records = parseVinylCatalog(File(directory, "catalog.json").readText(Charsets.UTF_8))
        assertFalse(records.single { it.file == "smoky-silver.webp" }.monochrome)
        assertTrue(records.single { it.file == "black-silver-marble.webp" }.monochrome)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateNames() {
        val record = """{"file":"same.webp","colors":[{"argb":-1,"population":1},{"argb":-16777216,"population":1}]}"""
        parseVinylCatalog("""{"records":[$record,$record]}""")
    }
}
