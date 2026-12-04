package com.nevoit.cirro.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nevoit.cirro.data.HomeRepository
import org.koin.compose.koinInject

@Composable
internal fun rememberAlbumExplicit(albumId: Long, fallback: Boolean): Boolean {
    if (fallback || albumId <= 0) return fallback
    val repository = koinInject<HomeRepository>()
    var metadata by remember(repository, albumId) {
        mutableStateOf(repository.albumMetadataSnapshot(albumId))
    }
    LaunchedEffect(repository, albumId) {
        if (metadata?.explicit == null) metadata = repository.albumMetadata(albumId)
    }
    return metadata?.explicit ?: fallback
}
