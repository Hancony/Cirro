package com.nevoit.cirro.playback

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevoit.cirro.R
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.core.interaction.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun MvFullscreenPlayer(connection: PlaybackConnection, artwork: MvVideoArtworkState) {
    val fullscreen = artwork.fullscreen
    MvFullscreenWindow(fullscreen)
    val requested = fullscreen.mediaId ?: return
    val video by remember(connection) {
        connection.state.map { it.song?.takeIf(NowPlaying::isMv) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember(connection) {
        connection.state.value.song?.takeIf(NowPlaying::isMv)
    })
    LaunchedEffect(fullscreen, video?.id) { fullscreen.updateVideo(video?.id) }
    val current = video?.takeIf { it.id == requested } ?: return
    BackHandler(onBack = fullscreen::close)

    var controlsVisible by remember(requested) { mutableStateOf(true) }
    var interaction by remember(requested) { mutableIntStateOf(0) }
    val playing by remember(connection) {
        connection.state.map { it.isPlayingOptimistic }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember(connection) { connection.state.value.isPlayingOptimistic })
    val seek = remember(connection, requested) { PlayerSeekState() }
    val dragging by seek.isDragging
    val onAction: () -> Unit = remember(requested) { { interaction++ } }
    LaunchedEffect(controlsVisible, playing, dragging, interaction) {
        if (controlsVisible && playing && !dragging) {
            delay(3_000.milliseconds)
            controlsVisible = false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = if (controlsVisible) "隐藏播放控制" else "显示播放控制",
            ) {
                controlsVisible = !controlsVisible
                interaction++
            }) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val ratio = current.videoAspectRatio?.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
            val width = minOf(maxWidth, maxHeight * ratio)
            Box(
                Modifier
                    .width(width)
                    .height(width / ratio)
            ) {
                MvVideoArtwork(artwork, Modifier.fillMaxSize(), cover = current.cover)
            }
        }
        AnimatedVisibility(
            controlsVisible, modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(180)), exit = fadeOut(tween(150))
        ) {
            MvFullscreenControls(connection, playing, seek, fullscreen::close, onAction)
        }
    }
}

@Composable
private fun MvFullscreenControls(
    connection: PlaybackConnection,
    playing: Boolean,
    seek: PlayerSeekState,
    onClose: () -> Unit,
    onAction: () -> Unit,
) {
    val white = remember { ColorProducer { Color.White } }
    val variant = remember { ColorProducer { Color.White.copy(alpha = .5f) } }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = .3f))
            .padding(12.dp)
    ) {
        Box(
            Modifier
                .align(Alignment.TopStart)
                .size(48.dp)
                .pressable(
                    role = Role.Button, indication = AlphaIndication(), onClick = onClose,
                ), contentAlignment = Alignment.Center
        ) {
            Icon(
                painterResource(R.drawable.chevron_left_nav),
                "退出全屏",
                Modifier.size(24.dp),
                tint = Color.White
            )
        }
        ImmersivePlayerControls(
            isPlaying = playing,
            onTogglePlay = remember(connection, onAction) {
                { onAction(); connection.togglePlayPause() }
            },
            onPrevious = remember(connection, onAction) {
                { onAction(); connection.seekBy(-15_000L) }
            },
            onNext = remember(connection, onAction) {
                { onAction(); connection.seekBy(15_000L) }
            },
            contentColor = white,
            modifier = Modifier.align(Alignment.Center),
            seekButtons = true,
        )
        PlayerProgress(
            stateFlow = connection.state,
            onSeek = remember(connection, onAction) {
                { position ->
                    onAction(); connection.seekTo(
                    position
                )
                }
            },
            seekState = seek,
            contentColor = white,
            contentVariantColor = variant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        )
    }
}

@Composable
private fun MvFullscreenWindow(fullscreen: MvFullscreenState) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    var session by remember(activity, view) { mutableStateOf<MvFullscreenWindowSession?>(null) }
    val active = fullscreen.mediaId != null
    val navigation = WindowInsets.navigationBarsIgnoringVisibility
    val visibleNavigation = WindowInsets.navigationBars
    val windowInfo = LocalWindowInfo.current
    val orientation = LocalConfiguration.current.orientation
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val trace = remember(activity, fullscreen) {
        if (activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) MvInsetsTrace() else null
    }
    DisposableEffect(fullscreen, trace) {
        val callback: ((String) -> Unit)? = trace?.let { logger -> { logger.event(it) } }
        fullscreen.insetsTrace = callback
        onDispose { if (fullscreen.insetsTrace === callback) fullscreen.insetsTrace = null }
    }
    DisposableEffect(trace, view, density, direction, navigation, visibleNavigation, windowInfo) {
        if (trace == null) return@DisposableEffect onDispose {}
        fun values(insets: WindowInsets) =
            "[${insets.getLeft(density, direction)},${insets.getTop(density)}," +
                    "${insets.getRight(density, direction)},${insets.getBottom(density)}]"

        val listener = ViewTreeObserver.OnPreDrawListener {
            val root = ViewCompat.getRootWindowInsets(view)
            val navType = WindowInsetsCompat.Type.navigationBars()
            val statusType = WindowInsetsCompat.Type.statusBars()
            trace.changed(
                "window.preDraw", "config=${activity.resources.configuration.orientation} " +
                        "requested=${activity.requestedOrientation} composeSize=${windowInfo.containerSize} view=${view.width}x${view.height} " +
                        "composeIgnoring=${values(navigation)} composeVisible=${
                            values(
                                visibleNavigation
                            )
                        } " +
                        "rootIgnoring=${root?.getInsetsIgnoringVisibility(navType)} rootVisible=${
                            root?.getInsets(
                                navType
                            )
                        } " +
                        "navVisible=${root?.isVisible(navType)} statusVisible=${
                            root?.isVisible(
                                statusType
                            )
                        } " +
                        "active=${fullscreen.mediaId != null} saved=${fullscreen.navigationRestore}"
            )
            true
        }
        view.viewTreeObserver.addOnPreDrawListener(listener)
        onDispose {
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(
                listener
            )
        }
    }
    DisposableEffect(activity, view, active) {
        if (active) {
            val current = MvFullscreenWindowSession(activity, view, trace)
            session = current
            current.enter()
            onDispose { current.restore() }
        } else onDispose {}
    }
    LaunchedEffect(session, active, view, density, direction, orientation) {
        if (active) return@LaunchedEffect
        fun observation(): MvNavigationInsets? {
            val size = windowInfo.containerSize
            if (size.width <= 0 || size.height <= 0) {
                trace?.changed("candidate.reject", "empty-window size=$size")
                return null
            }
            if ((orientation == Configuration.ORIENTATION_PORTRAIT) != (size.width <= size.height)) {
                trace?.changed(
                    "candidate.reject",
                    "orientation-mismatch config=$orientation size=$size"
                )
                return null
            }
            val actual = MvNavigationInsets(
                orientation,
                navigation.getLeft(density, direction),
                navigation.getTop(density),
                navigation.getRight(density, direction),
                navigation.getBottom(density)
            )
            if (visibleNavigation.getLeft(density, direction) != actual.left ||
                visibleNavigation.getTop(density) != actual.top ||
                visibleNavigation.getRight(density, direction) != actual.right ||
                visibleNavigation.getBottom(density) != actual.bottom
            ) {
                trace?.changed("candidate.reject", "compose-visible-differs actual=$actual")
                return null
            }
            return actual
        }
        snapshotFlow { observation() }.collectLatest { candidate ->
            if (candidate == null) return@collectLatest
            trace?.event("candidate.check value=$candidate saved=${fullscreen.navigationRestore}")
            fun reject(reason: String) {
                trace?.event("恢复检查未通过 / RESTORE_CHECK_REJECT reason=$reason candidate=$candidate")
            }
            // Neither a composition snapshot nor a single rotation callback proves that the
            // window has settled. Cancel this observation if Compose's insets change meanwhile.
            repeat(2) { withFrameNanos {} }
            if (observation() != candidate) {
                reject("candidate-changed"); return@collectLatest
            }
            val size = windowInfo.containerSize
            if (view.width != size.width || view.height != size.height) {
                reject("view-size-mismatch"); return@collectLatest
            }
            val rootInsets = ViewCompat.getRootWindowInsets(view)
                ?: run { reject("no-root-insets"); return@collectLatest }
            val type = WindowInsetsCompat.Type.navigationBars()
            if (!rootInsets.isVisible(type)) {
                reject("navigation-hidden"); return@collectLatest
            }
            val rootNavigation = rootInsets.getInsetsIgnoringVisibility(type)
            if (rootInsets.getInsets(type) != rootNavigation) {
                reject("root-visible-differs"); return@collectLatest
            }
            if (rootNavigation.left != candidate.left || rootNavigation.top != candidate.top ||
                rootNavigation.right != candidate.right || rootNavigation.bottom != candidate.bottom
            ) {
                reject("compose-root-differs root=$rootNavigation"); return@collectLatest
            }
            val saved = fullscreen.navigationRestore
            if (saved == null) {
                fullscreen.observeNavigationInsets(candidate)
            } else if (session?.restoredNavigationInsets() == rootNavigation) {
                if (fullscreen.finishNavigationRestore(saved, candidate)) {
                    trace?.event("========== 恢复检查通过 / RESTORE_CHECK_ACCEPT ========== saved=$saved actual=$candidate")
                    session = null
                } else reject("restoration-state-rejected saved=$saved actual=$candidate")
            } else reject("session-not-restored")
        }
    }
}

@Composable
internal fun rememberMvNavigationBarInsets(fullscreen: MvFullscreenState): WindowInsets {
    val navigation = WindowInsets.navigationBarsIgnoringVisibility
    val saved = fullscreen.navigationRestore
    return remember(navigation, saved) {
        // These insets belong to the normal page, which stays behind fullscreen. Apply the
        // saved value throughout rotation; window-info orientation can lag the actual layout.
        if (saved != null) {
            WindowInsets(saved.left, saved.top, saved.right, saved.bottom)
        } else navigation
    }
}

private class MvFullscreenWindowSession(
    private val activity: Activity,
    private val view: View,
    private val trace: MvInsetsTrace?,
) {
    private val window = activity.window
    private val controller = WindowCompat.getInsetsController(window, view)
    private val insets = ViewCompat.getRootWindowInsets(view)
    private val status = WindowInsetsCompat.Type.statusBars()
    private val navigation = WindowInsetsCompat.Type.navigationBars()
    private val statusVisible = insets?.isVisible(status) ?: true
    private val navigationVisible = insets?.isVisible(navigation) ?: true
    private val previousBehavior = controller.systemBarsBehavior
    private val previousNavigationAppearance = controller.isAppearanceLightNavigationBars
    private val previousOrientation = activity.requestedOrientation
    private val previousConfigurationOrientation = activity.resources.configuration.orientation
    private val keptAwake =
        window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
    private var restored = false

    fun enter() {
        trace?.event(
            "========== 窗口开始横屏 / WINDOW_ENTER ========== originalOrientation=$previousOrientation config=$previousConfigurationOrientation " +
                    "view=${view.width}x${view.height} nav=${
                        insets?.getInsetsIgnoringVisibility(
                            navigation
                        )
                    } navVisible=$navigationVisible statusVisible=$statusVisible"
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.isAppearanceLightNavigationBars = false
        controller.hide(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    fun restore() {
        if (restored) return
        restored = true
        trace?.event(
            "========== 窗口开始恢复 / WINDOW_RESTORE ========== requested=$previousOrientation " +
                    "config=${activity.resources.configuration.orientation} view=${view.width}x${view.height} " +
                    "nav=${
                        ViewCompat.getRootWindowInsets(view)
                            ?.getInsetsIgnoringVisibility(navigation)
                    }"
        )
        activity.requestedOrientation = previousOrientation
        controller.systemBarsBehavior = previousBehavior
        controller.isAppearanceLightNavigationBars = previousNavigationAppearance
        if (statusVisible) controller.show(status) else controller.hide(status)
        if (navigationVisible) controller.show(navigation) else controller.hide(navigation)
        if (!keptAwake) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ViewCompat.requestApplyInsets(view)
    }

    fun restoredNavigationInsets(): androidx.core.graphics.Insets? {
        if (activity.resources.configuration.orientation != previousConfigurationOrientation) return null
        if (view.width <= 0 || view.height <= 0) return null
        val portrait = previousConfigurationOrientation == Configuration.ORIENTATION_PORTRAIT
        if (portrait != (view.width <= view.height)) return null
        val current = ViewCompat.getRootWindowInsets(view) ?: return null
        if (current.isVisible(status) != statusVisible || current.isVisible(navigation) != navigationVisible) return null
        return current.getInsetsIgnoringVisibility(navigation)
    }
}
