package com.nevoit.cirro.data.model

import kotlinx.serialization.Serializable

@Serializable
data class SearchBrowseCard(
    val key: String = "",
    val title: String = "",
    val subtitle: String = "",
    val cover: String = "",
    val collection: CollectionInfo? = null,
    val radioSeed: Song? = null,
    val uri: String = "",
)

@Serializable
data class SearchBrowsePage(
    val cards: List<SearchBrowseCard> = emptyList(),
    val nextCursor: String? = null,
)
