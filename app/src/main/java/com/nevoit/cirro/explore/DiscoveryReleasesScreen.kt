package com.nevoit.cirro.explore

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import com.nevoit.cirro.data.model.DisplayPageKeys
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.detail.DisplayPageRoute
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.OpenCollectionFromCaller

internal const val FreshSongsTitle = "新歌精选"
internal const val NewAlbumsTitle = "新近发布"

@Composable
internal fun BoxScope.DiscoveryReleasesRoute(
    albums: Boolean,
    session: Session,
    onOpenCollection: OpenCollection,
    onOpenCard: OpenCollectionFromCaller,
    onBack: () -> Unit,
) {
    DisplayPageRoute(
        pageKey = if (albums) DisplayPageKeys.NewAlbums else DisplayPageKeys.FreshSongs,
        titleHint = if (albums) NewAlbumsTitle else FreshSongsTitle,
        session = session,
        onOpenCollection = onOpenCollection,
        onOpenCard = onOpenCard,
        onBack = onBack,
        backLabel = "返回探索",
    )
}
