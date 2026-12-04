package com.nevoit.cirro.playback

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.invoke
import com.nevoit.cirro.ui.SleepTimerContent
import com.nevoit.cirro.ui.SongMenuItem
import com.nevoit.cirro.ui.SongMenuAction
import com.nevoit.material.core.component.BottomPopupMenu
import com.nevoit.material.core.component.BottomPopupMenuColors
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.core.component.PopupMenu
import com.nevoit.material.core.component.PopupMenuAnchor
import com.nevoit.material.core.component.PopupMenuEntry
import org.koin.compose.koinInject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private fun NowPlaying.mvArtists(): List<Pair<Long, String>> = mvMetadata?.let { metadata ->
    metadata.artists.mapIndexedNotNull { index, name ->
        metadata.artistIds.getOrNull(index)?.takeIf { it > 0 && name.isNotBlank() }?.let { it to name }
    }.distinctBy { it.first }
}.orEmpty()

@Composable
internal fun MvArtistMenu(
    video: NowPlaying,
    onOpenCollection: OpenCollection,
    containerColor: ColorProducer,
    contentColor: ColorProducer,
    contentVariantColor: ColorProducer,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    val artists = remember(video.mvMetadata) { video.mvArtists() }
    val covers = remember { mutableMapOf<Long, String>() }
    val artistItems = artists.map { (id, name) ->
        PopupMenuEntry.Item(
            text = name,
            leadingContent = { ArtistMenuAvatar(id, covers, contentVariantColor) },
        ) { onOpenCollection(CollectionKind.ARTIST, id, name, "", "") }
    }
    val items = listOf(PopupMenuEntry.Item(
        text = "前往艺人",
        icon = painterResource(R.drawable.microphone_stand),
        subtitle = video.artist,
        enabled = artists.isNotEmpty(),
        submenu = if (artists.size > 1) artistItems else emptyList(),
    ) { artistItems.singleOrNull()?.onClick?.invoke() })
    PopupMenu(
        items = items,
        anchor = PopupMenuAnchor.TopStart,
        enabled = video.mvMetadata != null,
        containerColor = containerColor,
        contentColor = contentColor,
        contentVariantColor = contentVariantColor,
        content = content,
    )
}

@Composable
internal fun MvMoreButton(
    video: NowPlaying,
    connection: PlaybackConnection,
    onOpenCollection: OpenCollection,
    background: ColorProducer,
    tint: ColorProducer,
    menuColors: BottomPopupMenuColors,
) {
    val context = LocalContext.current
    val artists = remember(video.mvMetadata) { video.mvArtists() }
    val sleepTimer = koinInject<SleepTimer>()
    BottomPopupMenu(
        colors = menuColors,
        callerShape = remember { RoundedRectangle(20.dp) },
        callerContainerColor = background,
        menuContent = {
            val busy by connection.mvLikeBusy.collectAsState()
            val subscribed by remember(connection, video.id) {
                connection.state.map { state ->
                    state.song?.takeIf { it.isMv && it.id == video.id }?.mvMetadata?.subscribed
                }.distinctUntilChanged()
            }.collectAsState(initial = video.mvMetadata?.subscribed)
            var choosingArtist by remember { mutableStateOf(false) }
            var choosingSleep by remember { mutableStateOf(false) }
            val covers = remember { mutableMapOf<Long, String>() }
            val deadline by sleepTimer.deadline.collectAsState()
            Submenu(expanded = choosingArtist, onDismiss = { choosingArtist = false }) {
                artists.forEach { (id, name) ->
                    SongMenuItem(name, color = contentColor,
                        leadingContent = { ArtistMenuAvatar(id, covers, contentVariantColor) }) {
                        dismissThen(200) { onOpenCollection(CollectionKind.ARTIST, id, name, "", "") }
                    }
                }
            }
            Submenu(expanded = choosingSleep, onDismiss = { choosingSleep = false }) {
                SleepTimerContent(sleepTimer)
            }
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SongMenuAction(
                        text = if (subscribed == true) "取消喜爱" else "喜爱",
                        icon = if (subscribed == true) R.drawable.star_fill else R.drawable.star,
                        color = actionContentColor,
                        backgroundColor = actionContainerColor,
                        selected = subscribed == true,
                        enabled = subscribed != null && !busy,
                        onClick = connection::toggleMvLike,
                    )
                    SongMenuAction("分享", R.drawable.share, actionContentColor,
                        backgroundColor = actionContainerColor) {
                        dismissThen(200, finishBeforeAction = false) {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "${video.title} - ${video.artist}\nhttps://music.163.com/mv?id=${video.id}")
                            }
                            context.startActivity(Intent.createChooser(intent, "分享 MV"))
                        }
                    }
                }
                SongMenuItem("前往艺人", R.drawable.microphone_stand, contentColor,
                    enabled = artists.isNotEmpty(), subtitle = video.artist, subtitleColor = contentVariantColor) {
                    if (artists.size == 1) {
                        val (id, name) = artists.single()
                        dismissThen(200) { onOpenCollection(CollectionKind.ARTIST, id, name, "", "") }
                    } else choosingArtist = true
                }
                SongMenuItem("定时关闭", R.drawable.timer, contentColor,
                    subtitle = if (deadline != null) "计时中" else null, subtitleColor = contentVariantColor) {
                    choosingSleep = true
                }
            }
        },
    ) { openMenu ->
        CircleIconButton(R.drawable.ellipsis, "更多", background, tint,
            enabled = video.mvMetadata != null, onClick = openMenu, size = 40.dp)
    }
}

@Composable
internal fun MvLikeButton(
    video: NowPlaying,
    connection: PlaybackConnection,
    background: ColorProducer,
    tint: ColorProducer,
) {
    val busy by connection.mvLikeBusy.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(connection, context) {
        connection.mvMessages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val subscribed = video.mvMetadata?.subscribed
    CircleIconButton(
        iconRes = if (subscribed == true) R.drawable.star_fill else R.drawable.star,
        label = if (subscribed == true) "取消喜爱" else "喜爱",
        background = background,
        tint = tint,
        enabled = subscribed != null && !busy,
        onClick = connection::toggleMvLike,
        size = 40.dp,
    )
}
