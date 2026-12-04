package com.nevoit.cirro.lyrics.data

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.fromHtml
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class AppleAlbum(
    val id: String = "",
    val name: String = "",
    val artist: String = "",
    val trackCount: Int = 0,
    val releaseDate: String = "",
    val videoUrl: String? = null,
    val tracks: List<AppleAlbumTrack> = emptyList(),
    val portraitVideoUrl: String? = null,
    val description: String = "",
    @Transient val descriptionHtml: String = "",
)

@Serializable
data class AppleAlbumTrack(val name: String = "", val durationMs: Long = 0)

data class AppleAlbumSearchResult(val albums: List<AppleAlbum>, val storefront: String)

internal fun decodeAppleAlbumDescription(description: String): String =
    decodeRichAppleAlbumDescription(description).text

internal fun decodeRichAppleAlbumDescription(description: String): AnnotatedString =
    buildAnnotatedString {
        // Apple mixes inline HTML with plain newlines, which Html.fromHtml collapses as whitespace.
        for (paragraph in description.lineSequence()) {
            val decoded = AnnotatedString.fromHtml(paragraph)
            var offset = 0
            for (line in decoded.text.split('\n')) {
                val start = line.indexOfFirst { !it.isWhitespace() }
                if (start >= 0) {
                    val end = line.indexOfLast { !it.isWhitespace() } + 1
                    if (length > 0) append("\n\n")
                    append(decoded.subSequence(offset + start, offset + end))
                }
                offset += line.length + 1
            }
        }
    }
