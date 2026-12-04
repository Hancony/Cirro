package com.nevoit.cirro.playback.vinyl

import android.content.Context
import org.json.JSONObject

internal object VinylCatalog {
    @Volatile
    private var cached: List<VinylRecord>? = null

    fun load(context: Context): List<VinylRecord> = cached ?: synchronized(this) {
        cached ?: context.assets.open("vinyl/catalog.json").bufferedReader(Charsets.UTF_8).use {
            parseVinylCatalog(it.readText())
        }.also { cached = it }
    }
}

internal fun parseVinylCatalog(json: String): List<VinylRecord> {
    val records = JSONObject(json).getJSONArray("records")
    return List(records.length()) { index ->
        val record = records.getJSONObject(index)
        val file = record.getString("file")
        require(file.matches(Regex("[a-z]+(?:-[a-z]+)*\\.webp")))
        val colors = record.getJSONArray("colors")
        val originals = record.optJSONArray("originalColors")?.let { values ->
            List(values.length()) { colorIndex ->
                val hex = values.getString(colorIndex)
                require(hex.matches(Regex("#[0-9a-fA-F]{6}")))
                hex.substring(1).toInt(16) or 0xFF000000.toInt()
            }
        }
        val measured = List(colors.length()) { colorIndex ->
            val color = colors.getJSONObject(colorIndex)
            VinylColor(color.getInt("argb"), color.getInt("population"))
        }
        VinylRecord(file, measured, originals ?: measured.map { it.argb })
    }.also { records -> require(records.map { it.file }.distinct().size == records.size) }
}
