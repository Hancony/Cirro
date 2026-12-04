package com.nevoit.material.core.component

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.setOutline
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.kyant.shapes.RoundedRectangularShape
import com.kyant.shapes.UnevenRoundedRectangle
import com.nevoit.kinetic.layout.rememberKineticFlingBehavior
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.interaction.LocalIndicationColorProducer
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.navigation.shape.deviceCornerShape
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.local.ProvideContentColor
import com.nevoit.material.theme.tokens.Springs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private const val MenuBackgroundBleedPx = 2
private val MenuStackSpacing = 16.dp
private val SubmenuExitOutset = 8.dp

class BottomPopupMenuScope internal constructor(
    private val onDismiss: () -> Unit,
    private val onClosed: () -> Unit,
    private val actionScope: CoroutineScope,
    val contentColor: ColorProducer,
    val contentVariantColor: ColorProducer,
    val actionContainerColor: ColorProducer,
    val actionContentColor: ColorProducer,
    private val awaitCallerHandoff: suspend () -> Boolean,
    private val navigation: BottomPopupMenuNavigation,
    private val page: BottomPopupMenuPage?,
) {
    fun dismiss() = onDismiss()

    fun back() = navigation.back(onDismiss)

    /** [onDismiss] pops this level; [dismiss] still closes the entire menu. */
    @Composable
    fun Submenu(
        expanded: Boolean,
        onDismiss: () -> Unit,
        content: @Composable BottomPopupMenuScope.() -> Unit,
    ) {
        val latestContent = rememberUpdatedState(content)
        val latestDismiss = rememberUpdatedState(onDismiss)
        val locals = currentCompositionLocalContext
        val submenu = remember(navigation, page, locals) {
            BottomPopupMenuPage(page, { latestDismiss.value() }) {
                val scope = this
                CompositionLocalProvider(locals) { latestContent.value(scope) }
            }
        }
        LaunchedEffect(submenu, expanded) {
            if (expanded) navigation.show(submenu) else navigation.hide(submenu)
        }
        DisposableEffect(submenu) {
            onDispose { navigation.remove(submenu) }
        }
    }

    fun dismissThen(
        delayMillis: Long,
        finishBeforeAction: Boolean = true,
        action: () -> Unit,
    ) {
        dismiss()
        actionScope.launch {
            delay(delayMillis)
            if (finishBeforeAction && !awaitCallerHandoff()) onClosed()
            action()
        }
    }
}

object BottomPopupMenuDefaults {
    val Padding = 8.dp
    val AttachmentSpacing = 12.dp
    const val CallerHandoffDistance = 1f
}

enum class BottomPopupMenuSide { Top, Bottom, Start, End }

/** Follows the panel's transform and fade without participating in its caller reveal mask. */
class BottomPopupMenuAttachment(
    val side: BottomPopupMenuSide = BottomPopupMenuSide.Top,
    val spacing: Dp = BottomPopupMenuDefaults.AttachmentSpacing,
    val enterDelayMillis: Int = 0,
    val extraBounce: Double = 0.0,
    val content: @Composable BottomPopupMenuScope.() -> Unit,
) {
    init {
        require(spacing.value.isFinite() && spacing >= 0.dp)
        require(enterDelayMillis >= 0)
        require(extraBounce.isFinite() && extraBounce >= 0.0)
    }
}

class BottomPopupMenuColors(
    val container: ColorProducer,
    val content: ColorProducer,
    val contentVariant: ColorProducer,
    val actionContainer: ColorProducer,
    val actionContent: ColorProducer,
)

internal class BottomPopupMenuRequest(
    val owner: Any,
    val originInHost: Offset,
    val padding: Dp,
    val shape: androidx.compose.runtime.State<Shape>,
    val colors: androidx.compose.runtime.State<BottomPopupMenuColors?> = mutableStateOf(null),
    val caller: BottomPopupMenuCaller? = null,
    val callerPositionInHost: androidx.compose.runtime.State<Offset>? = null,
    val callerCoordinates: androidx.compose.runtime.State<LayoutCoordinates?>? = null,
    val callerHandoffDistance: Float = BottomPopupMenuDefaults.CallerHandoffDistance,
    val backDispatcherOwner: NavigationEventDispatcherOwner? = null,
    val maxWidth: androidx.compose.runtime.State<Dp> = mutableStateOf(Dp.Infinity),
    val attachment: androidx.compose.runtime.State<BottomPopupMenuAttachment?> = mutableStateOf(null),
    val content: @Composable BottomPopupMenuScope.() -> Unit,
) {
    var returning by mutableStateOf<BottomPopupMenuReturn?>(null)
    var presented by mutableStateOf(false)
}

internal class BottomPopupMenuReturn {
    var transform by mutableStateOf<Matrix?>(null)
    var origin = Offset.Zero
    var draw: (DrawScope.() -> Unit)? by mutableStateOf(null)
}

internal class BottomPopupMenuCaller(
    val boundsInHost: Rect,
    val shape: RoundedRectangularShape,
    val layer: GraphicsLayer,
    var containerColor: Color,
    var contentKey: Any? = null,
) {
    var recordingVersion by mutableStateOf(0)
}

internal class BottomPopupMenuHostState {
    var coordinates: LayoutCoordinates? by mutableStateOf(null)
    var request: BottomPopupMenuRequest? by mutableStateOf(null)
        private set
    var expanded: Boolean by mutableStateOf(false)
        private set

    fun show(request: BottomPopupMenuRequest) {
        this.request = request
        expanded = true
    }

    fun dismiss(owner: Any) {
        if (request?.owner === owner) expanded = false
    }

    fun finishDismiss(request: BottomPopupMenuRequest) {
        // A replaced menu or a reopened menu must survive an older exit animation's completion.
        if (this.request === request && !expanded) this.request = null
    }
}

private val LocalBottomPopupMenuHost = staticCompositionLocalOf<BottomPopupMenuHostState> {
    error("BottomPopupMenu must be inside BottomPopupMenuHost")
}

/**
 * [content] receives the callback to attach to the caller's button.
 * Setting [callerShape] transfers its recorded drawing to a revealing menu.
 * Changing [callerContentKey] refreshes that drawing without restarting the transition.
 * On return, the page resumes drawing within its caller's shorter side times [callerHandoffDistance].
 */
@Composable
fun BottomPopupMenu(
    menuContent: @Composable BottomPopupMenuScope.() -> Unit,
    modifier: Modifier = Modifier,
    padding: Dp = BottomPopupMenuDefaults.Padding,
    shape: Shape = deviceCornerShape(padding = padding, minRadius = 24.dp),
    enabled: Boolean = true,
    colors: BottomPopupMenuColors? = null,
    callerShape: RoundedRectangularShape? = null,
    callerContainerColor: ColorProducer? = null,
    callerHandoffDistance: Float = BottomPopupMenuDefaults.CallerHandoffDistance,
    maxWidth: Dp = Dp.Infinity,
    attachment: BottomPopupMenuAttachment? = null,
    callerContentKey: Any? = null,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    require(padding.value.isFinite() && padding >= 0.dp)
    require(callerShape == null || shape is RoundedRectangularShape)
    require(callerHandoffDistance.isFinite() && callerHandoffDistance >= 0f)
    require(maxWidth > 0.dp)
    val host = LocalBottomPopupMenuHost.current
    val owner = remember { Any() }
    val coordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val callerPosition = remember { mutableStateOf(Offset.Zero) }
    val callerLayer = if (callerShape != null) rememberGraphicsLayer() else null
    val latestMenu = rememberUpdatedState(menuContent)
    val latestShape = rememberUpdatedState(shape)
    val latestColors = rememberUpdatedState(colors)
    val latestMaxWidth = rememberUpdatedState(maxWidth)
    val callerLocals = currentCompositionLocalContext
    val latestAttachment = rememberUpdatedState(attachment?.let { attached ->
        BottomPopupMenuAttachment(
            attached.side,
            attached.spacing,
            attached.enterDelayMillis,
            attached.extraBounce
        ) {
            val scope = this
            CompositionLocalProvider(callerLocals) {
                CompositionLocalProvider(LocalIndicationColorProducer provides scope.contentColor) {
                    ProvideContentColor(MaterialTheme.colors.content) { attached.content(scope) }
                }
            }
        }
    })
    val backDispatcherOwner = LocalNavigationEventDispatcherOwner.current

    val openMenu = remember(
        host, owner, padding, enabled, callerLocals, callerShape, callerLayer, callerContainerColor,
        callerHandoffDistance, backDispatcherOwner,
        callerContentKey,
    ) {
        {
            val callerCoordinates = coordinates.value?.takeIf { it.isAttached }
            val hostCoordinates = host.coordinates?.takeIf { it.isAttached }
            val callerBounds = if (callerCoordinates != null && hostCoordinates != null) {
                hostCoordinates.localBoundingBoxOf(callerCoordinates, clipBounds = false)
            } else null
            if (enabled && callerBounds != null) {
                callerPosition.value = callerBounds.center
                host.show(
                    BottomPopupMenuRequest(
                        owner, callerBounds.center, padding, latestShape, latestColors,
                        caller = if (callerShape != null && callerLayer != null) {
                            BottomPopupMenuCaller(
                                callerBounds, callerShape, callerLayer,
                                callerContainerColor?.invoke() ?: Color.Unspecified,
                                callerContentKey,
                            )
                        } else null,
                        callerPositionInHost = callerPosition,
                        callerCoordinates = coordinates,
                        callerHandoffDistance = callerHandoffDistance,
                        backDispatcherOwner = backDispatcherOwner,
                        maxWidth = latestMaxWidth,
                        attachment = latestAttachment,
                    ) {
                        CompositionLocalProvider(callerLocals) {
                            CompositionLocalProvider(LocalIndicationColorProducer provides this@BottomPopupMenuRequest.contentColor) {
                                ProvideContentColor(MaterialTheme.colors.content) {
                                    latestMenu.value(this@BottomPopupMenuRequest)
                                }
                            }
                        }
                    }
                )
            }
        }
    }
    DisposableEffect(host, owner) {
        onDispose { host.dismiss(owner) }
    }
    LaunchedEffect(enabled) {
        if (!enabled) host.dismiss(owner)
    }
    Box(
        modifier = modifier
            .onGloballyPositioned { callerCoordinates ->
                coordinates.value = callerCoordinates
                host.coordinates?.takeIf { it.isAttached }?.let {
                    callerPosition.value =
                        it.localBoundingBoxOf(callerCoordinates, clipBounds = false).center
                }
            }
            .then(if (callerLayer != null) Modifier.drawWithContent {
                val request = host.request?.takeIf { it.owner === owner }
                if (request == null || !request.presented) {
                    callerLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(callerLayer)
                } else {
                    val caller = request.caller
                    if (caller != null) {
                        // Hidden callers still need to draw so indication release animations can
                        // replace their pressed display lists before the return replays them.
                        val recordingSize = IntSize(
                            caller.boundsInHost.width.toInt(), caller.boundsInHost.height.toInt(),
                        )
                        val offset = Offset(
                            (recordingSize.width - size.width) / 2f,
                            (recordingSize.height - size.height) / 2f,
                        )
                        // The DrawScope overload retargets drawContent's canvas into the recording.
                        callerLayer.record(size = recordingSize) {
                            translate(offset.x, offset.y) { this@drawWithContent.drawContent() }
                        }
                        if (caller.contentKey != callerContentKey) {
                            caller.containerColor =
                                callerContainerColor?.invoke() ?: Color.Unspecified
                            caller.contentKey = callerContentKey
                            caller.recordingVersion++
                        }
                    }
                    request.returning?.takeIf { it.transform != null }?.draw?.invoke(this)
                }
            } else Modifier)
    ) {
        content(openMenu)
    }
}

@Composable
fun BottomPopupMenuHost(
    modifier: Modifier = Modifier,
    scrimColor: Color = Color.Black.copy(alpha = 0.2f),
    containerColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.elevatedCardBackground),
    contentColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.content),
    contentVariantColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.contentVariant),
    actionContainerColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.menuActionBackground),
    actionContentColor: ColorProducer = rememberColorProducer(MaterialTheme.colors.onMenuAction),
    content: @Composable BoxScope.() -> Unit,
) {
    val state = remember { BottomPopupMenuHostState() }
    // Pending actions must survive removing the closed menu from composition.
    val actionScope = rememberCoroutineScope()
    val window = LocalActivity.current?.window
    val view = LocalView.current
    val menuExpanded = state.expanded
    DisposableEffect(window, view, menuExpanded) {
        if (window == null || !menuExpanded) return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        val navigationBars = WindowInsetsCompat.Type.navigationBars()
        val previousBehavior = controller.systemBarsBehavior
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(navigationBars)
        onDispose {
            controller.systemBarsBehavior = previousBehavior
            // A rapidly reopened menu can capture stale visibility while the bar is reappearing.
            controller.show(navigationBars)
        }
    }
    CompositionLocalProvider(LocalBottomPopupMenuHost provides state) {
        PopupMenuHost(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { state.coordinates = it },
            containerColor = containerColor,
            contentColor = contentColor,
            contentVariantColor = contentVariantColor,
        ) {
            content()
            val request = state.request
            if (request != null) {
                key(request) {
                    val navigation = remember { BottomPopupMenuNavigation() }
                    PopupMenuBackScope(request.backDispatcherOwner) {
                        val stack = listOf<BottomPopupMenuPage?>(null) + navigation.pages
                        stack.forEach { page ->
                            key(page) {
                                val pageRequest = if (page == null) request else remember(page) {
                                    BottomPopupMenuRequest(
                                        owner = request.owner,
                                        originInHost = request.originInHost,
                                        padding = request.padding,
                                        shape = request.shape,
                                        colors = request.colors,
                                        maxWidth = request.maxWidth,
                                        content = page.content,
                                    )
                                }
                                BottomPopupMenuLayer(
                                    host = state,
                                    actionScope = actionScope,
                                    request = pageRequest,
                                    navigation = navigation,
                                    page = page,
                                    expanded = state.expanded && page?.exiting != true,
                                    scrimColor = scrimColor,
                                    containerColor = request.colors.value?.container
                                        ?: containerColor,
                                    contentColor = request.colors.value?.content ?: contentColor,
                                    contentVariantColor = request.colors.value?.contentVariant
                                        ?: contentVariantColor,
                                    actionContainerColor = request.colors.value?.actionContainer
                                        ?: actionContainerColor,
                                    actionContentColor = request.colors.value?.actionContent
                                        ?: actionContentColor,
                                    onDismiss = { state.dismiss(request.owner) },
                                    onClosed = {
                                        if (page == null) state.finishDismiss(request)
                                        else navigation.finishDismiss(page)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomPopupMenuLayer(
    host: BottomPopupMenuHostState,
    actionScope: CoroutineScope,
    request: BottomPopupMenuRequest,
    navigation: BottomPopupMenuNavigation,
    page: BottomPopupMenuPage?,
    expanded: Boolean,
    scrimColor: Color,
    containerColor: ColorProducer,
    contentColor: ColorProducer,
    contentVariantColor: ColorProducer,
    actionContainerColor: ColorProducer,
    actionContentColor: ColorProducer,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
) {
    val translationProgress = page?.progress ?: remember { Animatable(0f) }
    val scaleProgress = remember { Animatable(if (page == null) 0f else 1f) }
    val opacity = remember { Animatable(if (page == null) 0f else 1f) }
    val menuLayer = rememberGraphicsLayer()
    val attachmentLayer = rememberGraphicsLayer()
    val caller = request.caller
    val callerLayer =
        if (caller != null) key(caller.recordingVersion) { rememberGraphicsLayer() } else null
    val menuPresentation = if (caller != null) rememberGraphicsLayer() else null
    var menuSize by remember { mutableStateOf(IntSize.Zero) }
    var attachmentSize by remember { mutableStateOf(IntSize.Zero) }
    val attachment = request.attachment.value
    val active = navigation.isActive(page)
    val children = navigation.childrenOf(page)
    val back = rememberUpdatedState { navigation.back(onDismiss) }
    val animateAttachment =
        attachment != null && (attachment.enterDelayMillis > 0 || attachment.extraBounce > 0.0)
    val attachmentTranslation =
        if (animateAttachment) remember { Animatable(0f) } else translationProgress
    val attachmentScale = if (animateAttachment) remember { Animatable(0f) } else scaleProgress
    val attachmentOpacity = if (animateAttachment) remember { Animatable(0f) } else opacity
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val attachmentGap = with(density) { attachment?.spacing?.roundToPx() ?: 0 }
    fun attachmentLayout() = bottomPopupMenuAttachmentLayout(
        menuSize,
        attachmentSize,
        attachment?.side ?: BottomPopupMenuSide.Top,
        attachmentGap,
        direction,
    )

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var viewportPosition by remember { mutableStateOf(Offset.Zero) }
    var viewportPlaced by remember { mutableStateOf(false) }
    var panelPlaced by remember { mutableStateOf(false) }
    val presentationReady = viewportPlaced && panelPlaced && menuSize != IntSize.Zero
    fun menuViewportPosition() = viewportPosition + attachmentLayout().menuViewportShift
    val returnOrigin = remember(expanded) {
        if (expanded) request.originInHost else request.callerPositionInHost?.value
            ?: request.originInHost
    }
    val returning = remember(request) { BottomPopupMenuReturn() }
    val drawReveal: DrawScope.() -> Unit = {
        if (caller != null && callerLayer != null && menuPresentation != null) {
            drawBottomPopupMenuReveal(
                request, caller, callerLayer, menuLayer, menuPresentation,
                scaleProgress.value, opacity.value, containerColor(),
                translationProgress.isRunning || scaleProgress.isRunning,
            )
        } else {
            drawLayer(menuLayer)
        }
        if (attachment != null && attachmentLayer.size != IntSize.Zero) {
            val scale = if (caller == null) {
                attachmentScale.value / scaleProgress.value.coerceAtLeast(0.0001f)
            } else bottomPopupMenuContentScale(
                caller.boundsInHost.size, menuSize.toSize(), attachmentScale.value,
                allowOvershoot = attachment.extraBounce > 0.0,
            )
            val translation = bottomPopupMenuTranslation(
                returnOrigin,
                menuViewportPosition(),
                viewportSize,
                menuSize,
                attachmentTranslation.value,
            ) - bottomPopupMenuTranslation(
                returnOrigin,
                menuViewportPosition(),
                viewportSize,
                menuSize,
                translationProgress.value,
            )
            val geometry = attachmentLayout()
            val offset = geometry.attachmentOffset - geometry.menuOffset
            attachmentLayer.pivotOffset =
                Offset(size.width / 2f - offset.x, size.height / 2f - offset.y)
            attachmentLayer.scaleX = scale
            attachmentLayer.scaleY = scale
            attachmentLayer.alpha = if (caller == null) {
                (attachmentOpacity.value / opacity.value.coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
            } else attachmentOpacity.value.coerceIn(0f, 1f)
            attachmentLayer.translationX = translation.x
            attachmentLayer.translationY = translation.y
            attachmentLayer.compositingStrategy =
                if (attachmentTranslation.isRunning || attachmentScale.isRunning) {
                    CompositingStrategy.Offscreen
                } else CompositingStrategy.Auto
            translate(offset.x.toFloat(), offset.y.toFloat()) { drawLayer(attachmentLayer) }
        }
    }
    SideEffect {
        // Publish ownership with the composition that has measured anchors. A layout callback can
        // otherwise make drawing visible after this frame's layer transform used empty geometry.
        request.presented = presentationReady
        request.returning = returning
        returning.draw = {
            val transform = returning.transform
            if (transform != null) {
                val menuCenter = menuViewportPosition() +
                        Offset(viewportSize.width / 2f, viewportSize.height - menuSize.height / 2f)
                val position =
                    returning.origin + (menuCenter - returnOrigin) * translationProgress.value -
                            Offset(menuSize.width / 2f, menuSize.height / 2f)
                withTransform({
                    transform(transform)
                    translate(position.x, position.y)
                }) {
                    // The receiver's bounds differ from the menu; resolve masks and pivots at menu size.
                    inset(0f, 0f, size.width - menuSize.width, size.height - menuSize.height) {
                        drawReveal()
                    }
                }
            }
        }
    }
    DisposableEffect(request) {
        onDispose { if (request.returning === returning) request.returning = null }
    }
    LaunchedEffect(expanded, returning) {
        if (expanded || caller == null) return@LaunchedEffect
        snapshotFlow {
            val coordinates = request.callerCoordinates?.value
            val hostCoordinates = host.coordinates
            coordinates?.isAttached == true && hostCoordinates?.isAttached == true &&
                    menuSize != IntSize.Zero && bottomPopupMenuWithinHandoffDistance(
                (menuViewportPosition() + Offset(
                    viewportSize.width / 2f, viewportSize.height - menuSize.height / 2f,
                ) - returnOrigin) * translationProgress.value,
                caller.boundsInHost.size,
                request.callerHandoffDistance,
            )
        }.first { it }
        val coordinates = request.callerCoordinates?.value?.takeIf { it.isAttached }
            ?: return@LaunchedEffect
        val hostCoordinates = host.coordinates?.takeIf { it.isAttached } ?: return@LaunchedEffect
        returning.origin =
            hostCoordinates.localBoundingBoxOf(coordinates, clipBounds = false).center
        // Freeze the conversion once: subsequent page transforms must carry the remaining spring.
        returning.transform = Matrix().also {
            // A layer returning to identity after overscroll can retain a stale Compose inverse cache.
            hostCoordinates.transformFrom(coordinates, it)
            it.invert()
        }
    }

    val menuScope = remember(
        onDismiss,
        onClosed,
        actionScope,
        contentColor,
        contentVariantColor,
        actionContainerColor,
        actionContentColor,
        returning,
        navigation,
        page,
    ) {
        BottomPopupMenuScope(
            onDismiss,
            onClosed,
            actionScope,
            contentColor,
            contentVariantColor,
            actionContainerColor,
            actionContentColor,
            awaitCallerHandoff = {
                if (caller == null) false else {
                    snapshotFlow {
                        returning.transform != null || host.request !== request ||
                                request.callerCoordinates?.value?.isAttached != true
                    }.first { it }
                    returning.transform != null
                }
            },
            navigation = navigation,
            page = page,
        )
    }
    // Keyed on "has a size" rather than on the size itself: the content can change size while the
    // menu closes, and re-keying here would cancel and relaunch the exit animation mid-flight.
    LaunchedEffect(
        expanded,
        presentationReady,
        attachment?.enterDelayMillis,
        attachment?.extraBounce
    ) {
        if (!presentationReady) {
            if (!expanded) onClosed()
            return@LaunchedEffect
        }
        suspend fun animate(
            translation: Animatable<Float, AnimationVector1D>,
            scale: Animatable<Float, AnimationVector1D>,
            alpha: Animatable<Float, AnimationVector1D>,
            extraBounce: Double = 0.0,
        ) = coroutineScope {
            launch {
                translation.animateTo(
                    targetValue = if (expanded) 1f else 0f,
                    animationSpec = Springs.smooth(
                        durationMillis = if (expanded || page != null) 300 else 450,
                        extraBounce = (if (page != null) 0.0 else if (expanded) 0.1 else 0.15) + extraBounce,
                        visibilityThreshold = 0.0001f,
                    ),
                )
            }
            launch {
                scale.animateTo(
                    targetValue = if (expanded || page != null) 1f else 0f,
                    animationSpec = Springs.smooth(
                        durationMillis = if (expanded) 400 else 250,
                        extraBounce = extraBounce,
                        visibilityThreshold = 0.0001f,
                    ),
                )
            }
            launch {
                alpha.animateTo(
                    targetValue = if (expanded || page != null) 1f else 0f,
                    animationSpec = if (expanded) {
                        Springs.smooth(durationMillis = 200, visibilityThreshold = 0.0001f)
                    } else {
                        tween(durationMillis = 200)
                    },
                )
            }
        }
        coroutineScope {
            launch { animate(translationProgress, scaleProgress, opacity) }
            if (animateAttachment) launch {
                if (expanded) delay(attachment.enterDelayMillis.toLong().milliseconds)
                animate(
                    attachmentTranslation,
                    attachmentScale,
                    attachmentOpacity,
                    attachment.extraBounce
                )
            }
        }
        if (!expanded) onClosed()
    }
    BackHandler(
        enabled = host.expanded && active,
        onBack = { back.value() },
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = opacity.value.coerceIn(0f, 1f) }
                .background(if (page == null) scrimColor else Color.Transparent)
                .then(
                    if (host.expanded && active) {
                        Modifier
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(pass = PointerEventPass.Initial)
                                    down.consume()
                                    var isTap = true
                                    do {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.changes.any {
                                                it.id != down.id ||
                                                        (it.position - down.position).getDistance() > viewConfiguration.touchSlop
                                            }) isTap = false
                                        // Consume only on the scrim, before the ancestor draggable sees movement.
                                        event.changes.forEach { it.consume() }
                                    } while (event.changes.any { it.pressed })
                                    if (isTap) back.value()
                                }
                            }
                            .semantics {
                                contentDescription =
                                    if (page == null) "关闭菜单" else "返回上一级菜单"
                                onClick {
                                    back.value()
                                    true
                                }
                            }
                    } else {
                        Modifier
                    }
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(request.padding)
                .consumeWindowInsets(PaddingValues(request.padding))
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewportSize = it }
                    .onGloballyPositioned { viewport ->
                        host.coordinates?.takeIf { it.isAttached }?.let {
                            // Both anchors share the host's moving coordinate space, including replayed exits.
                            viewportPosition = it.localPositionOf(viewport, Offset.Zero)
                            viewportPlaced = true
                        }
                    },
            ) {
                Layout(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = request.maxWidth.value)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val geometry = attachmentLayout()
                            val scale = if (caller == null) scaleProgress.value else 1f
                            val translation = if (page != null) Offset(
                                0f,
                                bottomPopupMenuSubmenuTranslation(
                                    menuSize.height,
                                    request.padding.toPx(),
                                    SubmenuExitOutset.toPx(),
                                    translationProgress.value,
                                ),
                            ) else bottomPopupMenuTranslation(
                                returnOrigin,
                                menuViewportPosition(),
                                viewportSize,
                                menuSize,
                                translationProgress.value,
                            )
                            // Apply live movement after the spring so following never gains animation lag.
                            val follow = if (expanded) Offset.Zero else {
                                (request.callerPositionInHost?.value ?: returnOrigin) - returnOrigin
                            }
                            transformOrigin = TransformOrigin(
                                (geometry.menuOffset.x + menuSize.width / 2f) / size.width.coerceAtLeast(
                                    1f
                                ),
                                (geometry.menuOffset.y + menuSize.height / 2f) / size.height.coerceAtLeast(
                                    1f
                                ),
                            )
                            scaleX = scale
                            scaleY = scale
                            translationX = translation.x + follow.x
                            translationY = translation.y + follow.y
                            if (caller == null) {
                                alpha = opacity.value.coerceIn(0f, 1f)
                            }
                        }
                        .graphicsLayer {
                            val progress = children.maxOfOrNull {
                                it.progress.value.coerceIn(0f, 1f)
                            } ?: 0f
                            val shrink = 1f - 0.05f * progress
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleX = shrink
                            scaleY = shrink
                            val retreat = children.maxOfOrNull {
                                (MenuStackSpacing.toPx() +
                                        (it.size.height - menuSize.height).coerceAtLeast(0)) *
                                        it.progress.value.coerceIn(0f, 1f)
                            } ?: 0f
                            // Tall parents must keep their top edge below the reserved status-bar inset.
                            translationY = -minOf(
                                retreat,
                                (viewportSize.height - size.height).coerceAtLeast(0f),
                            )
                            colorFilter = if (progress > 0f) {
                                ColorFilter.tint(
                                    Color.Black.copy(alpha = 0.2f * progress),
                                    BlendMode.SrcAtop
                                )
                            } else null
                        }
                        .semantics {
                            paneTitle = if (page == null) "菜单" else "子菜单"
                            isTraversalGroup = true
                            if (!active) hideFromAccessibility()
                        }
                        .drawWithContent {
                            if (expanded) drawContent()
                            val strategy =
                                if (translationProgress.isRunning || scaleProgress.isRunning) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            // Rasterize text at its layout size before the caller reveal scales it.
                            menuLayer.compositingStrategy = strategy
                            menuPresentation?.apply {
                                compositingStrategy = strategy
                                // Preserve the bleed when the fading presentation uses an offscreen buffer.
                                setOutsets(
                                    MenuBackgroundBleedPx, MenuBackgroundBleedPx,
                                    MenuBackgroundBleedPx, MenuBackgroundBleedPx,
                                )
                            }
                            if (caller == null && menuLayer.size != IntSize.Zero) {
                                menuLayer.setOutline(
                                    request.shape.value.createOutline(
                                        menuLayer.size.toSize(),
                                        layoutDirection,
                                        this
                                    )
                                )
                                menuLayer.clip = true
                            }
                            if (presentationReady && returning.transform == null) {
                                val geometry = attachmentLayout()
                                inset(
                                    geometry.menuOffset.x.toFloat(),
                                    geometry.menuOffset.y.toFloat(),
                                    size.width - geometry.menuOffset.x - menuSize.width,
                                    size.height - geometry.menuOffset.y - menuSize.height,
                                ) { drawReveal() }
                            }
                        },
                    content = {
                        Layout(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged {
                                    if (expanded && active) {
                                        menuSize = it
                                        page?.size = it
                                    }
                                }
                                .graphicsLayer()
                                .drawWithContent {
                                    if (expanded && active) menuLayer.record { this@drawWithContent.drawContent() }
                                }
                                .then(if (caller == null) Modifier.drawBehind {
                                    drawRect(containerColor())
                                } else Modifier),
                            content = {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .clickable(
                                                interactionSource = null,
                                                indication = null
                                            ) {})
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(
                                                state = rememberScrollState(),
                                                flingBehavior = rememberKineticFlingBehavior(),
                                                overscrollEffect = rememberOverscrollEffect(),
                                            ),
                                    ) {
                                        request.content(menuScope)
                                    }
                                }
                            },
                        ) { measurables, constraints ->
                            val menu = measurables.single().measure(constraints)
                            // Covered pages stay composed but unplaced to retain their state without hit targets.
                            // The exit draws the snapshot recorded while expanded, so the node has to report
                            // that snapshot's size as well: measuring the live content can give a different
                            // height (a like resolving, a submenu collapsing on the closing frame) and
                            // `drawLayer` anchors at the top-left, so the excess shows up as a blank strip
                            // at the bottom. Unplaced children cannot intercept taps — that is exactly why
                            // the exit never places them — so nothing is lost by ignoring the measured size.
                            val snapshot = menuLayer.size
                            val useSnapshot = (!expanded || !active) && snapshot.width > 0
                            layout(
                                width = if (useSnapshot) snapshot.width else menu.width,
                                height = if (useSnapshot) snapshot.height else menu.height,
                            ) {
                                // Exit keeps the recorded drawing, but unplaced children cannot intercept taps.
                                if (expanded && active) menu.place(0, 0)
                            }
                        }
                        if (attachment != null) {
                            Layout(
                                modifier = Modifier
                                    .graphicsLayer()
                                    .drawWithContent {
                                        if (expanded && active) attachmentLayer.record { this@drawWithContent.drawContent() }
                                    },
                                content = { Box { attachment.content(menuScope) } },
                            ) { measurables, constraints ->
                                val attached = measurables.single().measure(constraints)
                                val snapshot = attachmentLayer.size
                                val useSnapshot = (!expanded || !active) && snapshot != IntSize.Zero
                                val width = if (useSnapshot) snapshot.width else attached.width
                                val height = if (useSnapshot) snapshot.height else attached.height
                                layout(width, height) {
                                    if (expanded && active) attached.place(0, 0)
                                }
                            }
                        }
                    },
                ) { measurables, constraints ->
                    val gap = attachment?.spacing?.roundToPx() ?: 0
                    val side = attachment?.side ?: BottomPopupMenuSide.Top
                    val vertical =
                        side == BottomPopupMenuSide.Top || side == BottomPopupMenuSide.Bottom
                    val attached = measurables.getOrNull(1)?.measure(
                        constraints.copy(
                            minWidth = 0, minHeight = 0,
                            maxWidth = if (vertical) constraints.maxWidth else constraints.maxWidth / 2,
                            maxHeight = if (vertical) constraints.maxHeight / 2 else constraints.maxHeight,
                        ),
                    )
                    val extraWidth = if (attached != null && !vertical) attached.width + gap else 0
                    val extraHeight = if (attached != null && vertical) attached.height + gap else 0
                    val panelConstraints = constraints.copy(
                        minWidth = (constraints.minWidth - extraWidth).coerceAtLeast(0),
                        maxWidth = (constraints.maxWidth - extraWidth).coerceAtLeast(0),
                        minHeight = 0,
                        maxHeight = (constraints.maxHeight - extraHeight -
                                (page?.depth ?: 0) * MenuStackSpacing.roundToPx()).coerceAtLeast(
                            0
                        ),
                    )
                    val panel = measurables.first().measure(panelConstraints)
                    val attachedSize =
                        attached?.let { IntSize(it.width, it.height) } ?: IntSize.Zero
                    val geometry = bottomPopupMenuAttachmentLayout(
                        IntSize(panel.width, panel.height),
                        attachedSize,
                        side,
                        gap,
                        layoutDirection,
                    )
                    layout(geometry.size.width, geometry.size.height) {
                        panel.place(geometry.menuOffset)
                        attached?.place(geometry.attachmentOffset)
                        if (expanded) attachmentSize = attachedSize
                        panelPlaced = true
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawBottomPopupMenuReveal(
    request: BottomPopupMenuRequest,
    caller: BottomPopupMenuCaller,
    callerLayer: GraphicsLayer,
    menuLayer: GraphicsLayer,
    menuPresentation: GraphicsLayer,
    scaleProgress: Float,
    opacity: Float,
    color: Color,
    animating: Boolean,
) {
    val recordingDensity = Density(density, fontScale)
    val bounds = bottomPopupMenuRevealBounds(caller.boundsInHost.size, size, scaleProgress)
    // Resolve each endpoint at its own size; Capsule would otherwise grow with the reveal bounds.
    val start = caller.shape.corners(caller.boundsInHost.size, layoutDirection, this)
    val end = (request.shape.value as RoundedRectangularShape).corners(size, layoutDirection, this)
    val fraction = scaleProgress.coerceIn(0f, 1f)
    val topLeft = lerp(start.topLeft, end.topLeft, fraction).toDp()
    val topRight = lerp(start.topRight, end.topRight, fraction).toDp()
    val bottomRight = lerp(start.bottomRight, end.bottomRight, fraction).toDp()
    val bottomLeft = lerp(start.bottomLeft, end.bottomLeft, fraction).toDp()
    val ltr = layoutDirection == LayoutDirection.Ltr
    val shape = UnevenRoundedRectangle(
        topStart = if (ltr) topLeft else topRight,
        topEnd = if (ltr) topRight else topLeft,
        bottomEnd = if (ltr) bottomRight else bottomLeft,
        bottomStart = if (ltr) bottomLeft else bottomRight,
    )
    cornerMaskClip(bounds, shape) {
        if (callerLayer.size == IntSize.Zero) {
            callerLayer.record(recordingDensity, layoutDirection, caller.layer.size) {
                drawLayer(
                    caller.layer
                )
            }
        }
        val contentAlpha = opacity.coerceIn(0f, 1f)
        val callerColor =
            if (caller.containerColor == Color.Unspecified) color else caller.containerColor
        // The recording already contains translucent fills; backing them again compounds alpha.
        if (callerColor.alpha == 1f) drawRect(callerColor)
        val callerScale = minOf(
            bounds.width / caller.boundsInHost.width,
            bounds.height / caller.boundsInHost.height,
        )
        callerLayer.pivotOffset = Offset(callerLayer.size.width / 2f, callerLayer.size.height / 2f)
        callerLayer.scaleX = callerScale
        callerLayer.scaleY = callerScale
        callerLayer.alpha = 1f - contentAlpha
        translate(
            (size.width - caller.boundsInHost.width) / 2f,
            (size.height - caller.boundsInHost.height) / 2f,
        ) { drawLayer(callerLayer) }
        val contentScale =
            bottomPopupMenuContentScale(caller.boundsInHost.size, size, scaleProgress)
        menuLayer.pivotOffset = center
        menuLayer.scaleX = contentScale
        menuLayer.scaleY = contentScale
        val strategy = if (animating) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        menuLayer.compositingStrategy = strategy
        menuPresentation.compositingStrategy = strategy
        menuPresentation.record(recordingDensity, layoutDirection, menuLayer.size) {
            val background = bounds.inflate(MenuBackgroundBleedPx.toFloat())
            drawRect(color, topLeft = background.topLeft, size = background.size)
            drawLayer(menuLayer)
        }
        menuPresentation.alpha = contentAlpha
        drawLayer(menuPresentation)
    }
}

internal data class BottomPopupMenuAttachmentLayout(
    val size: IntSize,
    val menuOffset: IntOffset,
    val attachmentOffset: IntOffset,
    val menuViewportShift: Offset,
)

internal fun bottomPopupMenuAttachmentLayout(
    menu: IntSize,
    attachment: IntSize,
    side: BottomPopupMenuSide,
    spacing: Int,
    direction: LayoutDirection,
): BottomPopupMenuAttachmentLayout {
    if (attachment == IntSize.Zero) return BottomPopupMenuAttachmentLayout(
        menu,
        IntOffset.Zero,
        IntOffset.Zero,
        Offset.Zero
    )
    val vertical = side == BottomPopupMenuSide.Top || side == BottomPopupMenuSide.Bottom
    val size = if (vertical) IntSize(
        maxOf(menu.width, attachment.width),
        menu.height + spacing + attachment.height
    )
    else IntSize(menu.width + spacing + attachment.width, maxOf(menu.height, attachment.height))
    val attachmentFirst = side == BottomPopupMenuSide.Top ||
            side == BottomPopupMenuSide.Start && direction == LayoutDirection.Ltr ||
            side == BottomPopupMenuSide.End && direction == LayoutDirection.Rtl
    val menuOffset = if (vertical) {
        IntOffset(
            (size.width - menu.width) / 2,
            if (attachmentFirst) attachment.height + spacing else 0
        )
    } else IntOffset(
        if (attachmentFirst) attachment.width + spacing else 0,
        (size.height - menu.height) / 2
    )
    val attachmentOffset = if (vertical) {
        IntOffset(
            (size.width - attachment.width) / 2,
            if (attachmentFirst) 0 else menu.height + spacing
        )
    } else IntOffset(
        if (attachmentFirst) 0 else menu.width + spacing,
        (size.height - attachment.height) / 2
    )
    return BottomPopupMenuAttachmentLayout(
        size, menuOffset, attachmentOffset, Offset(
            menuOffset.x + menu.width / 2f - size.width / 2f,
            (menuOffset.y + menu.height - size.height).toFloat(),
        )
    )
}

internal fun bottomPopupMenuContentScale(
    caller: Size,
    panel: Size,
    progress: Float,
    allowOvershoot: Boolean = false
): Float {
    if (panel.width <= 0f || panel.height <= 0f) return 0f
    if (allowOvershoot) {
        val fraction = progress.coerceAtLeast(0f)
        return minOf(
            lerp(caller.width, panel.width, fraction) / panel.width,
            lerp(caller.height, panel.height, fraction) / panel.height,
        )
    }
    val bounds = bottomPopupMenuRevealBounds(caller, panel, progress)
    return minOf(bounds.width / panel.width, bounds.height / panel.height)
}

internal fun bottomPopupMenuWithinHandoffDistance(
    displacement: Offset,
    callerSize: Size,
    distance: Float,
): Boolean = displacement.getDistance() <= minOf(callerSize.width, callerSize.height) * distance

internal fun bottomPopupMenuSubmenuTranslation(
    menuHeight: Int,
    padding: Float,
    exitOutset: Float,
    progress: Float,
): Float = (menuHeight + padding + exitOutset) * (1f - progress)

internal fun bottomPopupMenuTranslation(
    originInWindow: Offset,
    viewportPositionInWindow: Offset,
    viewportSize: IntSize,
    menuSize: IntSize,
    progress: Float,
): Offset {
    // The viewport excludes the status bar and menu padding. Transformed menu bounds would feed
    // the animation back into its own coordinate calculation.
    val menuCenter = viewportPositionInWindow +
            Offset(viewportSize.width / 2f, viewportSize.height - menuSize.height / 2f)
    return (originInWindow - menuCenter) * (1f - progress)
}

internal fun bottomPopupMenuRevealBounds(callerSize: Size, menuSize: Size, progress: Float): Rect {
    val fraction = progress.coerceIn(0f, 1f)
    val width = lerp(callerSize.width, menuSize.width, fraction)
    val height = lerp(callerSize.height, menuSize.height, fraction)
    return Rect(
        (menuSize.width - width) / 2f,
        (menuSize.height - height) / 2f,
        (menuSize.width + width) / 2f,
        (menuSize.height + height) / 2f,
    )
}
