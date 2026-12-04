package com.nevoit.cirro.playback

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.ListenTogetherInvitationRepository
import com.nevoit.cirro.data.ListenTogetherInvitationState
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.ui.ProgressView
import com.nevoit.cirro.ui.rememberCoverRequest
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.ModalBottomDialog
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.sfcompose.symbols.AnimatedSFSymbol
import com.nevoit.sfcompose.symbols.LocalSFSymbolColor
import com.nevoit.sfcompose.symbols.SFSymbols
import com.nevoit.sfcompose.symbols.SymbolAnimation
import com.nevoit.sfcompose.symbols.SymbolAnimationState
import com.nevoit.sfcompose.symbols.SymbolDrawEffect
import com.nevoit.sfcompose.symbols.SymbolRenderingMode
import com.nevoit.sfcompose.symbols.SymbolScale
import com.nevoit.sfcompose.symbols.rememberSymbolAnimationState
import org.koin.compose.koinInject

@Composable
internal fun ListenTogetherInvitationEffect() {
    val repository = koinInject<ListenTogetherInvitationRepository>()
    val together = koinInject<ListenTogetherPlayback>()
    val playerUi = koinInject<PlayerUiController>()
    val context = LocalContext.current
    ListenTogetherDeviceConfirmation(together)
    ListenTogetherInviteFriends(together)
    LaunchedEffect(together, context) {
        together.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val account = koinInject<AccountRepository>()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by repository.state.collectAsStateWithLifecycle()
    val session by account.session.collectAsStateWithLifecycle()
    DisposableEffect(lifecycle, together) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> together.appForegrounded()
                Lifecycle.Event.ON_STOP -> together.appBackgrounded()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            together.appBackgrounded()
        }
    }
    LaunchedEffect(repository, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { repository.observe() }
    }
    val invitation = state.invitation ?: return
    val userId = (session as? Session.LoggedIn)?.profile?.userId
    if (invitation.userId != userId) return
    key(invitation.userId, invitation.version) {
        ListenTogetherInvitationSheet(
            state = state,
            onDismissed = { repository.dismiss(invitation) },
            onJoin = { dismiss ->
                together.accept(invitation) {
                    dismiss()
                    playerUi.open()
                }
            },
        )
    }
}

@Composable
private fun ListenTogetherInvitationSheet(
    state: ListenTogetherInvitationState,
    onDismissed: () -> Unit,
    onJoin: (dismiss: () -> Unit) -> Unit,
) {
    val invitation = state.invitation ?: return
    val joining by koinInject<ListenTogetherPlayback>().joining.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colors
    val closeButtonSize = 48.dp
    val closeButtonPadding = 12.dp
    val buttonModifier = Modifier
        .fillMaxWidth()
        .height(56.dp)
        .background(colors.primary, Capsule())
    val symbolState = rememberSymbolAnimationState()
    ModalBottomDialog(
        onDismissed = onDismissed,
        overlay = { dismiss ->
            CircleIconButton(
                iconRes = R.drawable.xmark,
                label = "关闭",
                background = colors.scrimNormal,
                tint = colors.primary,
                onClick = dismiss,
                size = closeButtonSize,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(closeButtonPadding),
            )
        },
    ) { dismiss ->
        VGap(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { paneTitle = "同播共享邀请" }
                .testTag("listen-together-invitation")
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ListenTogetherDialogHeader("与好友一起聆听，共同播放和控制音乐。", symbolState)
            VGap(36.dp)
            Text(
                text = "发起人",
                style = MaterialTheme.type.subHeadline,
                color = colors.contentVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.scrimNormal, RoundedRectangle(20.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(colors.scrimNormal),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = rememberCoverRequest(invitation.avatarUrl),
                        contentDescription = "${invitation.nickname}的头像",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                HGap()
                Text(
                    text = invitation.nickname,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.type.body
                )
            }
            VGap(36.dp)
            Box(
                modifier = buttonModifier.clickable(
                    role = Role.Button,
                    enabled = !joining,
                    onClick = { onJoin(dismiss) },
                    interactionSource = remember { MutableInteractionSource() },
                    indication = DimIndication(shape = Capsule(), color = colors.onPrimary)
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (joining) {
                    ProgressView(
                        modifier = Modifier.size(24.dp),
                        color = colors.onPrimary
                    )
                } else {
                    Text(
                        text = "加入",
                        color = colors.onPrimary,
                        style = MaterialTheme.type.body
                    )
                }
            }
        }
    }
}

@Composable
internal fun ListenTogetherDialogHeader(description: String, symbolState: SymbolAnimationState) {
    val colors = MaterialTheme.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedSFSymbol(
            symbol = SFSymbols.Shareplay.Medium.Animated,
            state = symbolState,
            modifier = Modifier
                .padding(4.dp)
                .height(80.dp),
            mode = SymbolRenderingMode.Hierarchical,
            contentDescription = null,
            scale = SymbolScale.Small,
            tint = LocalSFSymbolColor.current.copy(.8f),
            animation = SymbolAnimation(drawEffect = SymbolDrawEffect.On, startDelayMillis = 200)
        )
        Text("同播共享", style = MaterialTheme.type.title2Emphasized, color = colors.content)
        VGap(8.dp)
        Text(
            description,
            style = MaterialTheme.type.body,
            color = colors.contentVariant,
            textAlign = TextAlign.Center
        )
    }
}
