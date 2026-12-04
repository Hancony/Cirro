package com.nevoit.cirro.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.nevoit.cirro.R
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.ListenTogetherDeviceDecision
import com.nevoit.cirro.data.model.Session
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.core.component.ModalBottomDialog
import com.nevoit.material.core.component.ModalBottomDialogState
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.component.rememberModalBottomDialogState
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.sfcompose.symbols.rememberSymbolAnimationState
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun ListenTogetherDeviceConfirmation(together: ListenTogetherPlayback) {
    val binding by together.session.collectAsStateWithLifecycle()
    val current = binding ?: return
    key(current) {
        val state by current.session.state.collectAsStateWithLifecycle()
        val confirmation = state.confirmation?.takeIf { state.phase == "device_confirmation" }
        if (confirmation != null) {
            val scope = rememberCoroutineScope()
            val account by koinInject<AccountRepository>().session.collectAsStateWithLifecycle()
            ListenTogetherDeviceConfirmationDialog(
                deviceName = confirmation.deviceName,
                avatarUrl = (account as? Session.LoggedIn)?.profile?.avatarUrl,
                enabled = !state.requestPending,
                onResume = { scope.launch { together.decideDevice(ListenTogetherDeviceDecision.RESUME) } },
                onKeepRemote = { scope.launch { together.decideDevice(ListenTogetherDeviceDecision.KEEP_REMOTE) } },
            )
        }
    }
}

@Composable
internal fun ListenTogetherDeviceConfirmationDialog(
    deviceName: String,
    avatarUrl: String?,
    onResume: () -> Unit,
    onKeepRemote: () -> Unit,
    enabled: Boolean = true,
    state: ModalBottomDialogState = rememberModalBottomDialogState(initiallyOpen = true),
) {
    val colors = MaterialTheme.colors
    val symbolState = rememberSymbolAnimationState()
    ModalBottomDialog(
        state = state,
        overlay = {
            CircleIconButton(
                iconRes = R.drawable.xmark,
                label = "关闭",
                background = colors.scrimNormal,
                tint = colors.primary,
                onClick = onKeepRemote,
                enabled = enabled,
                size = 48.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp),
            )
        },
    ) {
        VGap(24.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .semantics { paneTitle = "同播共享设备确认" }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ListenTogetherDialogHeader("你正在另一台设备上共享音乐。", symbolState)
            VGap(36.dp)
            SessionAction("在此设备继续", enabled, primary = true, onClick = onResume)
            VGap()
            SessionAction("保持其他设备播放", enabled, onClick = onKeepRemote)
        }
    }
}

@Composable
private fun SessionAction(
    label: String,
    enabled: Boolean,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colors
    val background = if (primary) colors.primary else colors.scrimNormal
    val content = if (primary) colors.onPrimary else colors.content
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(background, Capsule())
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = DimIndication(shape = Capsule(), color = content),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = content, style = MaterialTheme.type.body)
    }
}
