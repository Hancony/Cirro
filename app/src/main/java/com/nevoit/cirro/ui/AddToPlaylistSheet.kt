package com.nevoit.cirro.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.model.Playlist
import com.nevoit.cirro.data.model.Session
import com.nevoit.kinetic.layout.indicator.ScrollIndicatorSpec
import com.nevoit.material.core.component.BottomSheet
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.ModalTopBarShade
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Springs
import com.nevoit.sfcompose.symbols.SFSymbol
import com.nevoit.sfcompose.symbols.SFSymbols

internal class AddToPlaylistRequest(
    val songId: Long,
    val userId: Long,
    val viewModel: SongMenuViewModel,
)

internal val LocalOpenAddToPlaylistSheet =
    staticCompositionLocalOf<(AddToPlaylistRequest) -> Unit> { {} }

@Composable
internal fun AddToPlaylistSheet(request: AddToPlaylistRequest, onDismissed: () -> Unit) {
    val state by request.viewModel.state.collectAsStateWithLifecycle()
    val session by request.viewModel.session.collectAsStateWithLifecycle()
    val userId = (session as? Session.LoggedIn)?.profile?.userId
    LaunchedEffect(userId) {
        if (userId != request.userId) onDismissed()
    }
    AddToPlaylistSheet(
        state = state,
        onRetry = request.viewModel::loadPlaylists,
        onAdd = { playlist ->
            request.viewModel.addToPlaylist(request.songId, playlist)
        },
        onDismissed = onDismissed,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddToPlaylistSheet(
    state: SongMenuViewModel.UiState,
    onRetry: () -> Unit,
    onAdd: (Playlist) -> Unit,
    onDismissed: () -> Unit,
) {
    val colors = MaterialTheme.colors
    var query by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val searchActive = searching || query.isNotEmpty()
    val imeVisible = WindowInsets.isImeVisible
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun closeSearch() {
        query = ""
        searching = false
        searchFocused = false
        keyboard?.hide()
        focus.clearFocus()
    }

    val playlists = remember(state.playlists, query) {
        val term = query.trim()
        state.playlists.orEmpty().filter { it.name.contains(term, ignoreCase = true) }
    }
    val listState = rememberLazyListState()
    val contentTop = 72.dp
    val bottom = maxOf(
        WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding(),
        WindowInsets.ime.asPaddingValues().calculateBottomPadding(),
    ) + 24.dp
    BottomSheet(onDismissed = onDismissed) { dismiss ->
        BackHandler(enabled = searchActive) {
            if (imeVisible) keyboard?.hide() else closeSearch()
        }
        VerticalStack(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .semantics { paneTitle = "添加到播放列表" }
                .testTag("add-to-playlist-sheet"),
            contentPadding = PaddingValues(top = contentTop, bottom = bottom),
            scrollIndicator = ScrollIndicatorSpec(startPadding = contentTop, endPadding = bottom),
        ) {
            item(key = "search") {
                Column(Modifier.padding(horizontal = 12.dp)) {
                    ListSearchField(
                        query = query,
                        focused = searchFocused,
                        onQueryChange = { query = it },
                        onFocusChange = {
                            searchFocused = it
                            // Hiding the IME clears field focus but must retain the search session.
                            if (it) searching = true
                        },
                        onDismiss = ::closeSearch,
                        placeholder = "查找播放列表",
                    )
                    VGap()
                }
            }
            if (!searchActive) item(key = "create") {
                val shape = remember { ItemPosition.Single.roundedShape() }
                Row(
                    modifier = Modifier
                        .animateItem(tween(200), Springs.crisp(), tween(200))
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .background(colors.cardBackground, shape)
                        .semantics(mergeDescendants = true) {
                            role = Role.Button
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(colors.scrimNormal, RoundedRectangle(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SFSymbol(
                            symbol = SFSymbols.Plus,
                            contentDescription = null,
                            pointSize = 32.dp,
                            tint = colors.content.copy(alpha = 0.5f),
                        )
                    }
                    HGap()
                    Text(
                        "新建播放列表",
                        style = MaterialTheme.type.body,
                        color = colors.content,
                    )
                }
                VGap(24.dp)
            }
            when {
                state.playlistError != null -> item(key = "error") {
                    LoadFailure(onRetry = onRetry, modifier = Modifier.padding(24.dp))
                }

                playlists.isEmpty() && query.isBlank() -> item(key = "empty") {
                    PlaylistSheetStatus("暂无播放列表")
                }

                else -> itemsIndexed(
                    playlists,
                    key = { _, playlist -> playlist.id }) { index, playlist ->
                    val shape = resolvePosition(playlists.size, index).roundedShape()
                    Row(
                        modifier = Modifier
                            .animateItem(tween(200), Springs.crisp(), tween(200))
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .background(
                                colors.cardBackground,
                                shape
                            )
                            .clickable(
                                enabled = state.addingPlaylistId == null,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = DimIndication(shape = shape)
                            ) {
                                dismiss()
                                onAdd(playlist)
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = rememberCoverRequest(playlist.cover),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedRectangle(8.dp)),
                        )
                        HGap()
                        Column(Modifier.weight(1f)) {
                            Text(
                                playlist.name,
                                style = MaterialTheme.type.body,
                                color = colors.content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${playlist.trackCount} 首歌曲",
                                style = MaterialTheme.type.footnote,
                                color = colors.contentVariant,
                            )
                        }
                    }
                    if (index < playlists.lastIndex) VGap(4.dp)
                }
            }
        }
        ModalTopBarShade(listState = listState)
        CircleIconButton(
            iconRes = R.drawable.xmark,
            label = "关闭",
            background = colors.scrimNormal,
            tint = colors.primary,
            onClick = dismiss,
            size = 48.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
        )
    }
}

@Composable
private fun PlaylistSheetStatus(text: String) {
    Text(
        text,
        color = MaterialTheme.colors.contentVariant,
        style = MaterialTheme.type.body,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 24.dp),
    )
}
