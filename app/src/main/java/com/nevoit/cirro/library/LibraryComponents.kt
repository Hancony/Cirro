package com.nevoit.cirro.library

import com.nevoit.cirro.home.OpenLibraryAlbum
import com.nevoit.cirro.home.invoke

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nevoit.cirro.data.HomeRepository
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.LibraryCollection
import com.nevoit.cirro.data.model.albumDisplayTitle
import com.nevoit.cirro.home.OpenCollectionFromCaller
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.ui.CollectionCard
import com.nevoit.cirro.ui.rememberCoverRequest
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.DimIndication
import org.koin.compose.koinInject

internal val AlbumGridMinSize = 140.dp

@Composable
internal fun LibraryAlbumGridCard(
    album: LibraryCollection,
    onOpenLibraryAlbum: OpenLibraryAlbum,
    modifier: Modifier = Modifier,
    onOpenCard: OpenCollectionFromCaller? = null,
) {
    val info = rememberLibraryCollectionInfo(album.info)
    val title = albumDisplayTitle(info.title, info.albumType)
    val palette = koinInject<CoverPalette>()

    LaunchedEffect(album.info.cover) {
        palette.prefetch(album.info.cover)
    }
    Column(modifier.padding(horizontal = 6.dp)) {
        CollectionCard(
            title = title,
            explicit = info.explicit,
            subtitle = info.author.takeIf(String::isNotBlank),
            model = rememberCoverRequest(album.info.cover),
            onClick = {
                onOpenLibraryAlbum(
                    album.info.id,
                    title,
                    album.info.cover,
                    info.author,
                    info.explicit,
                )
            },
            modifier = Modifier.fillMaxWidth(),
            indication = DimIndication(),
            callerKey = "library-album" to album.info.id,
            onClickFromCaller = onOpenCard?.let { open ->
                { caller ->
                    open(CollectionKind.ALBUM, album.info.id, title, album.info.cover, info.author, caller, info.explicit)
                }
            },
        )
        VGap(16.dp)
    }
}

@Composable
private fun rememberLibraryCollectionInfo(info: CollectionInfo): CollectionInfo {
    if (info.kind != CollectionKind.ALBUM) return info
    val repository = koinInject<HomeRepository>()
    var metadata by remember(repository, info.id) {
        mutableStateOf(repository.albumMetadataSnapshot(info.id))
    }
    LaunchedEffect(repository, info.id, info.albumType, info.author) {
        if (info.albumType.isEmpty() || metadata?.artists == null || metadata?.explicit == null) {
            metadata = repository.albumMetadata(info.id)
        }
    }
    return info.copy(
        albumType = info.albumType.ifEmpty { metadata?.type.orEmpty() },
        explicit = metadata?.explicit ?: info.explicit,
        author = metadata?.artists?.filter(String::isNotBlank)?.joinToString(" & ")
            .orEmpty().ifBlank { info.author },
    )
}
