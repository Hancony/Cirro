package com.nevoit.cirro.playback

import com.nevoit.cirro.backend.CirroBackend

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.ListenTogetherApi
import com.nevoit.cirro.data.ListenTogetherException
import com.nevoit.cirro.data.ListenTogetherFriend
import com.nevoit.cirro.data.ListenTogetherLog
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.data.redactRealtimeUrls
import com.nevoit.cirro.ui.LoadFailure
import com.nevoit.cirro.ui.ProgressView
import com.nevoit.cirro.ui.rememberCoverRequest
import com.nevoit.kinetic.layout.indicator.ScrollIndicatorSpec
import com.nevoit.material.core.component.BottomSheet
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.ModalTopBarShade
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.sfcompose.symbols.rememberSymbolAnimationState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.koin.compose.koinInject

@Composable
internal fun ListenTogetherInviteFriends(together: ListenTogetherPlayback) {
    val visible by together.inviteFriendsVisible.collectAsStateWithLifecycle()
    if (!visible) return
    val account = koinInject<AccountRepository>()
    val backend = koinInject<CirroBackend>()
    val log = koinInject<ListenTogetherLog>()
    val session by account.session.collectAsStateWithLifecycle()
    val userId = (session as? Session.LoggedIn)?.profile?.userId
    var friends by remember(userId) { mutableStateOf<List<ListenTogetherFriend>?>(null) }
    var loadFailed by remember(userId) { mutableStateOf(false) }
    var invitationFailed by remember(userId) { mutableStateOf(false) }
    var invitationSent by remember(userId) { mutableStateOf(false) }
    var retry by remember(userId) { mutableIntStateOf(0) }
    val inviting by together.invitingFriend.collectAsStateWithLifecycle()
    val joining by together.joining.collectAsStateWithLifecycle()
    LaunchedEffect(userId, retry, backend) {
        friends = null
        loadFailed = false
        if (userId == null) return@LaunchedEffect
        val result = ListenTogetherApi(backend, userId).mutualFollows()
        currentCoroutineContext().ensureActive()
        if ((account.session.value as? Session.LoggedIn)?.profile?.userId != userId) return@LaunchedEffect
        result.fold(
            onSuccess = { friends = it },
            onFailure = {
                loadFailed = true
                log.warn(
                    "ListenTogetherSync",
                    "friends failed code=${(it as? ListenTogetherException)?.code} " +
                            "message=${redactRealtimeUrls(it.message.orEmpty())}"
                )
            },
        )
    }
    ListenTogetherInviteFriendsSheet(
        friends = friends,
        loadError = when {
            userId == null -> "登录后即可邀请好友。"
            loadFailed -> "暂时无法获取好友。"
            else -> null
        },
        invitationFailed = invitationFailed,
        invitingUserId = inviting,
        enabled = !joining && inviting == null && !invitationSent,
        onRetry = if (userId != null) ({ retry++ }) else null,
        onInvite = { friend, dismiss ->
            if (userId != null) {
                invitationFailed = false
                together.invite(userId, friend) { result ->
                    if (result.isSuccess) {
                        invitationSent = true
                        dismiss()
                    } else invitationFailed = true
                }
            }
        },
        onDismissed = together::hideInviteFriends,
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ListenTogetherInviteFriendsSheet(
    friends: List<ListenTogetherFriend>?,
    loadError: String?,
    invitationFailed: Boolean,
    invitingUserId: Long?,
    enabled: Boolean,
    onRetry: (() -> Unit)?,
    onInvite: (ListenTogetherFriend, dismiss: () -> Unit) -> Unit,
    onDismissed: () -> Unit,
) {
    val colors = MaterialTheme.colors
    val bottom =
        WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val symbolState = rememberSymbolAnimationState()
    val listState = rememberLazyListState()
    BottomSheet(onDismissed = onDismissed) { dismiss ->
        VerticalStack(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .semantics { paneTitle = "邀请好友同播共享" }
                .testTag("listen-together-invite-friends"),
            contentPadding = PaddingValues(
                start = 24.dp,
                top = 48.dp,
                end = 24.dp,
                bottom = bottom + 24.dp
            ),
            scrollIndicator = ScrollIndicatorSpec(
                startPadding = 72.dp,
                endPadding = bottom + 24.dp
            ),
        ) {
            item(key = "header") {
                Column {
                    ListenTogetherDialogHeader("邀请好友一起聆听，共同播放和控制音乐。", symbolState)
                    VGap(36.dp)
                }
            }
            if (invitationFailed) item(key = "invitation-error") {
                Text(
                    "邀请未发送，请重试。",
                    color = colors.contentVariant,
                    style = MaterialTheme.type.body,
                    modifier = Modifier
                        .animateItem(tween(200), null, tween(200))
                        .padding(bottom = 16.dp)
                )
            }
            when {
                loadError != null -> item(key = "load-error") {
                    Box(
                        Modifier
                            .animateItem(tween(200), null, tween(200))
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (onRetry != null) {
                            LoadFailure(onRetry, Modifier)
                        } else {
                            Text(loadError, color = colors.contentVariant, style = MaterialTheme.type.body)
                        }
                    }
                }

                friends == null -> Unit
                friends.isEmpty() -> item(key = "empty") {
                    Text(
                        "还没有可邀请的好友。",
                        color = colors.contentVariant,
                        style = MaterialTheme.type.body,
                        modifier = Modifier
                            .animateItem(tween(200), null, tween(200))
                            .fillMaxWidth()
                            .padding(vertical = 24.dp)
                    )
                }

                else -> itemsIndexed(
                    friends,
                    key = { _, friend -> friend.userId }) { index, friend ->
                    Column(Modifier.animateItem(tween(200), null, tween(200))) {
                        InviteFriendRow(
                            friend,
                            invitingUserId == friend.userId,
                            enabled
                        ) { onInvite(friend, dismiss) }
                        if (index < friends.lastIndex) VGap()
                    }
                }
            }
        }
        ModalTopBarShade(listState = listState, threshold = 0.dp)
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
private fun InviteFriendRow(
    friend: ListenTogetherFriend,
    sending: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.scrimNormal, remember { RoundedRectangle(20.dp) })
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.scrimNormal),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = rememberCoverRequest(friend.avatarUrl), contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        HGap()
        Column(Modifier.weight(1f)) {
            Text(
                friend.nickname, color = colors.content, style = MaterialTheme.type.body,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (friend.online) Text(
                "在线",
                color = colors.contentVariant,
                style = MaterialTheme.type.footnote
            )
        }
        HGap()
        if (sending) ProgressView(
            modifier = Modifier
                .padding(8.dp)
                .size(24.dp)
                .testTag("listen-together-invite-sending"),
            dark = !MaterialTheme.darkTheme
        ) else Text(
            text = if (friend.canInvite) "邀请" else "已邀请",
            color = if (friend.canInvite) colors.primary else colors.contentVariant,
            style = MaterialTheme.type.body,
            modifier = Modifier
                .clickable(
                    enabled = enabled && friend.canInvite,
                    role = Role.Button,
                    interactionSource = null,
                    indication = AlphaIndication(),
                    onClick = onClick,
                )
                .padding(8.dp),
        )
    }
}
