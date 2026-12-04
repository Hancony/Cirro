package com.nevoit.cirro.playback

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.ListenTogetherListeningTime
import com.nevoit.cirro.data.ListenTogetherRoomUser
import com.nevoit.cirro.data.ListenTogetherSessionNotice
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.ui.ProgressView
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.Text
import com.nevoit.material.theme.MaterialTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun ListenTogetherPlayerHeader(
    connection: PlaybackConnection,
    color: ColorProducer,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    val binding by connection.listenTogetherSession.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val pats = remember(binding) { Channel<Long>(Channel.CONFLATED) }
    LaunchedEffect(binding) {
        binding?.session?.notices?.collect { notice ->
            if (notice is ListenTogetherSessionNotice.Pat) pats.trySend(notice.targetUserId)
        }
    }
    val status = binding?.session?.state?.collectAsStateWithLifecycle()?.value
    val account by koinInject<AccountRepository>().session.collectAsStateWithLifecycle()
    val presentation = remember(status, account, binding) {
        val current = binding
        if (current != null && status != null) {
            listenTogetherPlayerPresentation(
                status,
                current.session.userId,
                (account as? Session.LoggedIn)?.profile,
                current.invitedUser,
            )
        } else null
    }
    ListenTogetherPlayerHeader(
        presentation, color, modifier,
        onPat = { self -> binding?.let { current -> scope.launch { current.session.pat(self) } } },
        pats = pats, visible = visible,
    )
}

@Composable
internal fun ListenTogetherPlayerHeader(
    presentation: ListenTogetherPlayerPresentation?,
    color: ColorProducer,
    modifier: Modifier = Modifier,
    onPat: (Boolean) -> Unit = {},
    pats: Channel<Long>? = null,
    visible: Boolean = true,
) {
    var retained by remember { mutableStateOf<ListenTogetherPlayerPresentation?>(null) }
    val opacity = remember { Animatable(0f) }
    if (presentation != null) SideEffect { retained = presentation }
    LaunchedEffect(presentation != null, visible) {
        val showing = presentation != null && visible
        opacity.animateTo(if (showing) 1f else 0f, tween(250))
        if (presentation == null) retained = null
    }
    // Keep the last avatars and their layout until fade-out completes, even after the session clears.
    val shown = presentation ?: retained ?: return
    val currentPresentation by rememberUpdatedState(shown)
    val interactive = visible && presentation != null
    val selfBounce = remember { Animatable(1f) }
    val peerBounce = remember { Animatable(1f) }
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(pats, haptic, lifecycleOwner) {
        if (pats != null) lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            for (target in pats) {
                val bounce =
                    if (target == currentPresentation.self.userId) selfBounce else peerBounce
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                launch {
                    bounce.snapTo(0f)
                    bounce.animateTo(1f, tween(1_000, easing = LinearEasing))
                }
            }
        }
    }
    Row(
        modifier = modifier
            .layout { measurable, constraints ->
                val row = measurable.measure(constraints)
                layout(row.width, row.height) {
                    if (opacity.value > 0f) row.place(0, 0)
                }
            }
            .graphicsLayer { alpha = opacity.value }
            .semantics { if (!interactive) hideFromAccessibility() }
            .padding(bottom = 12.dp)
    ) {
        ListenTogetherAvatar(
            shown.self, false, color, selfBounce,
            interactive && !shown.peerPending, onDoubleTap = { onPat(true) })
        HGap()
        ListenTogetherAvatar(
            shown.peer, shown.peerPending, color, peerBounce,
            interactive && !shown.peerPending, onDoubleTap = { onPat(false) })
    }
}

@Composable
internal fun ListenTogetherDuration(clock: ListenTogetherListeningTime?, color: ColorProducer) {
    val durationSeconds by produceState(clock?.secondsAt(SystemClock.elapsedRealtime()), clock) {
        if (clock == null) {
            value = null
            return@produceState
        }
        while (isActive) {
            val nowMs = SystemClock.elapsedRealtime()
            value = clock.secondsAt(nowMs)
            if (!clock.running) break
            delay((1_000 - (nowMs - clock.sampledAtMs).coerceAtLeast(0) % 1_000).milliseconds)
        }
    }
    val duration = formatListenTogetherDuration(durationSeconds)
    Text(
        text = duration,
        color = color(),
        style = MaterialTheme.type.body,
        modifier = Modifier.semantics {
            contentDescription =
                if (durationSeconds == null) "正在获取同播共享时长" else "已同播共享 $duration"
        },
    )
}

@Composable
private fun ListenTogetherAvatar(
    user: ListenTogetherRoomUser?, pending: Boolean, color: ColorProducer,
    bounce: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    enabled: Boolean, onDoubleTap: () -> Unit,
) {
    val avatarUrl = user?.avatarUrl?.takeIf { it.isNotBlank() }
    val context = LocalContext.current
    val avatarSize = with(LocalDensity.current) { 48.dp.roundToPx() }
    val request = remember(avatarUrl, context, avatarSize) {
        ImageRequest.Builder(context).data(avatarUrl).size(avatarSize).build()
    }
    val painter = rememberAsyncImagePainter(model = request, contentScale = ContentScale.Crop)
    val imageState by painter.state.collectAsState()
    var loaded by remember(user?.userId) { mutableStateOf<Painter?>(null) }
    val success = (imageState as? AsyncImagePainter.State.Success)
        ?.takeIf { it.result.request.data == avatarUrl }
    // Sparse member updates and replacement requests must not clear a decoded avatar during a fade.
    if (success != null) SideEffect { loaded = success.painter }
    val displayed = success?.painter ?: loaded
    Box(
        Modifier
            .size(48.dp)
            .graphicsLayer {
                val progress = bounce.value
                val remaining = 1f - progress
                transformOrigin = TransformOrigin(0.5f, 1f)
                rotationZ = 12f * remaining * remaining * sin(progress * 6 * PI).toFloat()
            }
            .combinedClickable(
                enabled = enabled, interactionSource = null, indication = null,
                onDoubleClick = onDoubleTap, onClickLabel = "双击头像拍一拍", onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .graphicsLayer { alpha = if (pending) 0.35f else 1f }
                .background(color().copy(alpha = 0.15f))
                .semantics {
                    contentDescription = user?.nickname?.let { "${it}的头像" } ?: "对方头像"
                },
            contentAlignment = Alignment.Center,
        ) {
            if (displayed != null) Image(
                painter = displayed,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (pending) ProgressView(
            modifier = Modifier.size(24.dp),
            color = Color.White
        )
    }
}
