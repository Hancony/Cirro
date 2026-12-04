package com.nevoit.cirro.data.model

import kotlinx.serialization.Serializable

@Serializable
data class MvMetadata(
    val artists: List<String> = emptyList(),
    val artistIds: List<Long> = emptyList(),
    val subscribed: Boolean? = null,
) {
    val artistText: String get() = Song(id = 0, artists = artists).artistText
}
