package com.nevoit.cirro.data.model

import kotlinx.serialization.Serializable

@Serializable
data class AlbumMetadata(
    val type: String = "",
    /** null is a legacy type-only cache entry; an empty list means the album has no artist credit. */
    val artists: List<String>? = null,
    /** null means the cache predates explicit metadata and still needs a background refresh. */
    val explicit: Boolean? = null,
)

fun AlbumMetadata?.artistsOr(fallback: List<String>): List<String> =
    this?.artists?.filter(String::isNotBlank)?.takeIf { it.isNotEmpty() } ?: fallback
