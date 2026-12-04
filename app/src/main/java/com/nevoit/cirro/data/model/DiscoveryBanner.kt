package com.nevoit.cirro.data.model

import kotlinx.serialization.Serializable

@Serializable
data class DiscoveryBanner(
    val image: String,
    val mainTitle: String,
    val name: String,
    val typeTitle: String,
    val targetKind: String,
    val targetId: Long,
) {
    val label: String get() = mainTitle.ifBlank { name.ifBlank { typeTitle } }
}

@Serializable
internal data class DiscoveryPage(
    val banners: List<DiscoveryBanner> = emptyList(),
    val sections: List<DiscoverySection> = emptyList(),
    val continuation: String? = null,
)

@Serializable
internal data class DiscoverySection(
    val code: String,
    val title: String,
    val collections: List<CollectionInfo> = emptyList(),
    val songColumns: List<List<Song>> = emptyList(),
)

@Serializable
internal data class DiscoveryReleases(
    val songs: List<Song> = emptyList(),
    val followedSongs: List<Song> = emptyList(),
    val collections: List<CollectionInfo> = emptyList(),
)
