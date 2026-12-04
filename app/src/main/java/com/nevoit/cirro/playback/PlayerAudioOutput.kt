package com.nevoit.cirro.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.R
import com.nevoit.cirro.ui.ProgressView
import com.nevoit.cirro.ui.rememberCoverRequest
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.component.BottomPopupMenu
import com.nevoit.material.core.component.BottomPopupMenuAttachment
import com.nevoit.material.core.component.BottomPopupMenuColors
import com.nevoit.material.core.component.BottomPopupMenuDefaults
import com.nevoit.material.core.component.HGap
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.core.interaction.DimIndication
import com.nevoit.material.core.interaction.pressable
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Springs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal const val OutputSelectedToneDark = 30
internal const val OutputSelectedToneLight = 85
private val ShareListeningHeight = 56.dp

@Composable
internal fun PlayerAudioOutputButton(
    connection: PlaybackConnection,
    menuColors: BottomPopupMenuColors,
    iconTint: ColorProducer,
    selectedBackground: ColorProducer,
    selectedColor: ColorProducer,
    selectedTint: ColorProducer,
    enabled: Boolean,
) {
    val binding by connection.listenTogetherSession.collectAsStateWithLifecycle()
    val status = binding?.session?.state?.collectAsStateWithLifecycle()?.value
    val sharing = status != null && !status.closed && status.roomStatus in 1..2
    val together = koinInject<ListenTogetherPlayback>()
    val scope = rememberCoroutineScope()
    var leaving by remember(binding) { mutableStateOf(false) }
    val padding = BottomPopupMenuDefaults.Padding
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val side =
        (LocalWindowInfo.current.containerDpSize.height - maxOf(statusBar, padding) - padding -
                ShareListeningHeight - BottomPopupMenuDefaults.AttachmentSpacing)
            .coerceAtLeast(1.dp)
    BottomPopupMenu(
        // Keep the row height unchanged while recording the caller at its full visual size.
        modifier = Modifier
            .size(28.dp)
            .wrapContentSize(Alignment.Center, unbounded = true),
        colors = menuColors,
        enabled = enabled,
        maxWidth = side,
        callerContentKey = sharing,
        callerShape = remember(sharing) { RoundedRectangle(14.dp) },
        callerContainerColor = remember(sharing, selectedBackground) {
            ColorProducer { if (sharing) selectedBackground() else Color.Transparent }
        },
        attachment = BottomPopupMenuAttachment {
            Row(
                Modifier
                    .then(if (sharing) Modifier.fillMaxWidth() else Modifier.wrapContentWidth())
                    .height(ShareListeningHeight)
                    .cornerMaskClip(remember { Capsule() })
                    .drawBehind { drawRect(menuColors.container()) }
                    .then(
                        if (sharing) Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = {},
                        ) else Modifier.clickable(
                            role = Role.Button,
                            interactionSource = null,
                            indication = DimIndication(
                                color = menuColors.content(),
                                shape = Capsule()
                            ),
                            onClick = { dismissThen(200) { together.showInviteFriends() } },
                        )
                    )
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.shareplay),
                    contentDescription = null,
                    tint = menuColors.content,
                    modifier = Modifier.size(24.dp),
                )
                HGap()
                OutputText("同播共享", menuColors.content, MaterialTheme.type.body)
                if (sharing) {
                    HGap(8.dp)
                    Box(Modifier.weight(1f)) {
                        ListenTogetherDuration(status.listeningTime, menuColors.contentVariant)
                    }
                    if (leaving) {
                        ProgressView(
                            modifier = Modifier.size(24.dp),
                            color = menuColors.content()
                        )
                    } else {
                        OutputText(
                            text = "结束",
                            color = menuColors.actionContent, style = MaterialTheme.type.body,
                            modifier = Modifier.clickable(
                                enabled = !leaving && status.phase != "ending",
                                role = Role.Button,
                                interactionSource = null,
                                indication = AlphaIndication(),
                                onClick = {
                                    leaving = true
                                    scope.launch {
                                        if (together.leave().isSuccess) dismiss()
                                        leaving = false
                                    }
                                },
                            )
                        )
                    }
                }
            }
        },
        menuContent = {
            PlayerAudioOutputPanel(
                connection,
                menuColors.content,
                menuColors.contentVariant,
                selectedColor,
                selectedTint,
            )
        },
    ) { open ->
        Box(
            Modifier
                .size(if (sharing) 40.dp else 28.dp)
                .wrapContentSize(Alignment.Center, unbounded = true)
                .requiredSize(56.dp)
                .pressable(
                    enabled = enabled,
                    role = Role.Button,
                    indication = AlphaIndication(),
                    onClick = open
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (sharing) R.drawable.shareplay else R.drawable.airplay),
                contentDescription = if (sharing) "同播共享与音频输出" else "音频输出",
                modifier = Modifier
                    .drawBehind {
                        if (sharing) drawCircle(
                            color = selectedBackground(),
                            radius = 20.dp.toPx(),
                        )
                    }
                    .size(28.dp),
                tint = iconTint
            )
        }
    }
}

@Composable
private fun PlayerAudioOutputPanel(
    connection: PlaybackConnection,
    tint: ColorProducer,
    variantTint: ColorProducer,
    selectedColor: ColorProducer,
    selectedTint: ColorProducer,
) {
    val context = LocalContext.current
    val outputs = remember(context) { AudioOutputRoutes.create(context) }
    val devices by outputs.state.collectAsState()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    var bluetoothAllowed by remember(context) {
        mutableStateOf(hasOutputRoutingPermission(context))
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            bluetoothAllowed = hasOutputRoutingPermission(context)
        }
    LaunchedEffect(active, context) {
        if (active) bluetoothAllowed = hasOutputRoutingPermission(context)
    }
    DisposableEffect(outputs, active, bluetoothAllowed) {
        if (active) outputs.start()
        onDispose { outputs.stop() }
    }
    LaunchedEffect(outputs, context) {
        outputs.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val song by remember(connection) {
        connection.state.map { it.song }.distinctUntilChanged()
    }.collectAsState(initial = remember(connection) { connection.state.value.song })
    AudioOutputPanelContent(
        song, devices, tint, selectedColor, selectedTint,
        onSelect = outputs::select,
        onVolume = outputs::setVolume,
        bluetoothPermissionNeeded = !bluetoothAllowed,
        requestBluetoothPermission = { permission.launch(outputRoutingPermissions()) },
        variantTint = variantTint,
    )
}

@Composable
internal fun AudioOutputPanelContent(
    song: NowPlaying?,
    devices: List<AudioOutputDevice>,
    tint: ColorProducer,
    selectedColor: ColorProducer,
    selectedTint: ColorProducer,
    onSelect: (String) -> Unit,
    onVolume: (String, Float) -> Unit,
    bluetoothPermissionNeeded: Boolean,
    requestBluetoothPermission: () -> Unit,
    variantTint: ColorProducer? = null,
    spectrum: @Composable () -> Unit = { PlayingOutputIndicator(tint, Modifier.size(32.dp)) },
) {
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics { paneTitle = "音频输出" }
            .padding(16.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = rememberCoverRequest(song?.cover), contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .cornerMaskClip(remember { RoundedRectangle(10.dp) }),
            )
            HGap()
            Column(Modifier.weight(1f)) {
                OutputText(song?.title.orEmpty(), tint, MaterialTheme.type.body)
                VGap(2.dp)
                OutputText(
                    song?.artist.orEmpty(),
                    variantTint ?: tint,
                    MaterialTheme.type.subHeadline
                )
            }
            HGap()
            spectrum()
        }
        VGap(16.dp)
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(devices, key = { it.id }) { device ->
                AudioOutputRow(device, tint, selectedColor, selectedTint, onSelect, onVolume)
            }
            if (bluetoothPermissionNeeded) item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clickable(onClick = requestBluetoothPermission)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.hifispeaker),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = tint
                    )
                    HGap()
                    OutputText("允许访问蓝牙设备", tint, MaterialTheme.type.body)
                }
            }
        }
    }
}

@Composable
private fun LazyItemScope.AudioOutputRow(
    device: AudioOutputDevice,
    tint: ColorProducer,
    selectedColor: ColorProducer,
    selectedTint: ColorProducer,
    onSelect: (String) -> Unit,
    onVolume: (String, Float) -> Unit,
) {
    val capsule = remember { Capsule() }
    val isPhone = device.kind == AudioOutputKind.Speaker
    val deviceName = if (isPhone) "手机" else device.name
    val currentDevice by rememberUpdatedState(device)
    val changeVolume by rememberUpdatedState(onVolume)
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember(device.id) { mutableStateOf(false) }
    var dragLevel by remember(device.id) { mutableFloatStateOf(device.level) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val adjustable = device.selected && device.adjustable && device.maxVolume > 0
    val input = if (adjustable) {
        Modifier
            .draggable(
                rememberDraggableState { delta ->
                    dragLevel = (dragLevel + (if (rtl) -delta else delta) / width).coerceIn(0f, 1f)
                    changeVolume(currentDevice.id, dragLevel)
                },
                Orientation.Horizontal,
                onDragStarted = { dragLevel = currentDevice.level; dragging = true },
                onDragStopped = { dragging = false },
            )
            .pointerInput(device.id, rtl) {
                detectTapGestures { position ->
                    val fraction = (position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    changeVolume(currentDevice.id, if (rtl) 1f - fraction else fraction)
                }
            }
            .semantics {
                contentDescription = "${deviceName}音量"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    device.level,
                    0f..1f,
                    (device.maxVolume - 1).coerceAtLeast(0)
                )
                setProgress { changeVolume(device.id, it.coerceIn(0f, 1f)); true }
            }
    } else if (!device.selected) {
        Modifier.clickable(enabled = device.enabled) { onSelect(device.id) }
    } else Modifier
    Row(
        Modifier
            .animateItem(
                fadeInSpec = tween(200),
                fadeOutSpec = tween(200),
                placementSpec = Springs.crisp()
            )
            .fillMaxWidth()
            .height(56.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .cornerMaskClip(capsule)
            .drawBehind {
                val color = selectedColor()
                drawRect(color, alpha = 0.25f)
                if (device.selected) {
                    val level = if (dragging) dragLevel else device.level
                    drawRect(
                        color, topLeft = Offset(if (rtl) size.width * (1f - level) else 0f, 0f),
                        size = Size(size.width * level, size.height)
                    )
                }
            }
            .then(input)
            .semantics { stateDescription = if (device.selected) "当前输出" else device.kind.label }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (device.selected) selectedTint else tint
        Icon(
            painter = painterResource(device.icon),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = color
        )
        HGap()
        OutputText(deviceName, color, MaterialTheme.type.body, modifier = Modifier.weight(1f))
        if (device.selected) Icon(
            painter = painterResource(R.drawable.checkmark),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = color
        )
    }
}

@Composable
private fun OutputText(
    text: String,
    color: ColorProducer,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier = modifier,
        color = color(),
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun hasOutputRoutingPermission(context: Context): Boolean = outputRoutingPermissions().all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

private fun outputRoutingPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN
    )

    Build.VERSION.SDK_INT >= 31 -> arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
    else -> emptyArray()
}
