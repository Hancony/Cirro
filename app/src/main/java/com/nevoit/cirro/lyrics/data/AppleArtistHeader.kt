package com.nevoit.cirro.lyrics.data

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class AppleArtistHeader(
    val videoUrl: String? = null,
    val nameLogo: AppleArtistNameLogo? = null,
    val name: String = "",
    val artworkUrl: String = "",
    val biography: String = "",
    val bornOrFormed: String = "",
    val origin: String = "",
    val genres: List<String> = emptyList(),
    val isGroup: Boolean = false,
)

internal fun appleArtistArtworkUrl(template: String, size: Int): String =
    template.takeIf { it.startsWith("https://") }.orEmpty()
        .replace("{w}", size.toString()).replace("{h}", size.toString())
        .replace("{f}", "jpg").replace("{c}", "bb")

internal fun localizedArtistProfile(chinese: AppleArtistHeader?, fallback: AppleArtistHeader?): AppleArtistHeader? {
    if (chinese == null && fallback == null) return null
    val base = chinese ?: AppleArtistHeader()
    return base.copy(
        name = base.name.ifBlank { fallback?.name.orEmpty() },
        artworkUrl = base.artworkUrl.ifBlank { fallback?.artworkUrl.orEmpty() },
        // Only the Chinese catalog may supply biography text; other regions fill factual fields.
        biography = chinese?.biography.orEmpty(),
        bornOrFormed = base.bornOrFormed.ifBlank { fallback?.bornOrFormed.orEmpty() },
        origin = base.origin.ifBlank { fallback?.origin.orEmpty() },
        genres = base.genres.ifEmpty { fallback?.genres.orEmpty() },
        isGroup = chinese?.isGroup ?: fallback?.isGroup ?: false,
    )
}

@Serializable
data class AppleArtistNameLogo(
    val url: String,
    val width: Int,
    val height: Int,
) {
    fun thumbnail(maxWidth: Int, maxHeight: Int): AppleArtistNameLogo? {
        if (
            width <= 0 || height <= 0 || maxWidth <= 0 || maxHeight <= 0 ||
            !url.startsWith("https://") || !url.contains("{w}") || !url.contains("{h}") ||
            !url.substringAfterLast('/').contains('.')
        ) return null
        val scale = minOf(1.0, maxWidth.toDouble() / width, maxHeight.toDouble() / height)
        val targetWidth = (width * scale).roundToInt().coerceIn(1, maxWidth)
        val targetHeight = (height * scale).roundToInt().coerceIn(1, maxHeight)
        return copy(
            // Apple 的 Logo 默认也给 JPG 模板，透明背景需要请求 PNG。
            url = url.replaceAfterLast('.', "png").replace("{w}", targetWidth.toString())
                .replace("{h}", targetHeight.toString())
                .replace("{c}", "bb"),
            width = targetWidth,
            height = targetHeight,
        )
    }
}
