package com.nevoit.cirro.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.nevoit.cirro.R
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.AppleArtistRepository
import com.nevoit.cirro.data.CollectionRepository
import com.nevoit.cirro.data.UiSettingsStore
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.lyrics.data.AppleArtistHeader
import com.nevoit.cirro.lyrics.data.appleArtistArtworkUrl
import com.nevoit.cirro.lyrics.data.decodeRichAppleAlbumDescription
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.ui.LoadFailure
import com.nevoit.cirro.ui.isListTopBlurSupported
import com.nevoit.cirro.ui.listTopBlur
import com.nevoit.cirro.ui.rememberTopShadeAlpha
import com.nevoit.kinetic.layout.indicator.ScrollIndicatorSpec
import com.nevoit.material.core.animation.animatePremultipliedColorAsState
import com.nevoit.material.core.component.BottomSheet
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.core.component.ModalTopBar
import com.nevoit.material.core.component.ModalTopBarShade
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.layout.LocalOverscrollVisualOffset
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.core.layout.isScrolledPast
import com.nevoit.material.core.modifier.BlurInputScale
import com.nevoit.material.core.modifier.progressiveTopBlur
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.theme.MaterialTheme
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.compose.koinInject

@Serializable
internal data class ArtistDetailsRequest(
    val id: Long,
    val name: String,
    val cover: String,
    val description: String,
    val appleArtwork: String = "",
)

internal val LocalOpenArtistDetails =
    staticCompositionLocalOf<(ArtistDetailsRequest) -> Unit> { {} }

@Composable
internal fun ArtistDetailsSheet(request: ArtistDetailsRequest, onDismissed: () -> Unit) {
    MaterialTheme(darkTheme = true, specs = MaterialTheme.specs, type = MaterialTheme.type) {
        ArtistDetailsContent(request, onDismissed)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtistDetailsContent(request: ArtistDetailsRequest, onDismissed: () -> Unit) {
    val artists = koinInject<AppleArtistRepository>()
    val collections = koinInject<CollectionRepository>()
    val palette = koinInject<CoverPalette>()
    val session by koinInject<AccountRepository>().session.collectAsStateWithLifecycle()
    val followUserId = (session as? Session.LoggedIn)?.profile?.userId
    var followDays by remember(request.id, followUserId) { mutableStateOf<Long?>(null) }
    val blurEnabled by koinInject<UiSettingsStore>().listBlurEnabled.collectAsStateWithLifecycle()
    val useListBlur = blurEnabled && isListTopBlurSupported()
    var profileJson by rememberSaveable(request.id) { mutableStateOf<String?>(null) }
    var fallbackCover by rememberSaveable(request.id) { mutableStateOf(request.cover) }
    var fallbackDescription by rememberSaveable(request.id) { mutableStateOf(request.description) }
    var failed by rememberSaveable(request.id) { mutableStateOf(false) }
    var loading by remember(request.id) { mutableStateOf(profileJson == null) }
    var attempt by remember(request.id) { mutableIntStateOf(0) }
    val profile = remember(profileJson) {
        profileJson?.takeIf(String::isNotEmpty)
            ?.let { Json.decodeFromString<AppleArtistHeader>(it) }
    }
    LaunchedEffect(request.id, followUserId, attempt) {
        followDays = collections.artistFollowDays(request.id).getOrNull()
    }
    LaunchedEffect(request.id, attempt) {
        if (profileJson != null && attempt == 0) return@LaunchedEffect
        loading = true
        failed = false
        try {
            val info = collections.info(CollectionKind.ARTIST, request.id).getOrNull()
            fallbackCover = fallbackCover.ifBlank { info?.cover.orEmpty() }
            fallbackDescription = fallbackDescription.ifBlank { info?.description.orEmpty() }
            val match = artists.cached(request.id) ?: artists.resolve(
                request.id,
                request.name.ifBlank { info?.title.orEmpty() },
                collections.tracks(CollectionKind.ARTIST, request.id).getOrThrow(),
            )
            val result = match?.let { artists.profile(it) }
            profileJson = result?.let { Json.encodeToString(it) }.orEmpty()
            failed = match != null && result == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            profileJson = ""
            failed = true
        } finally {
            loading = false
        }
    }

    val appleArtwork = profile?.artworkUrl.orEmpty().ifBlank { request.appleArtwork }
    val appleCover =
        remember(appleArtwork) { appleArtistArtworkUrl(appleArtwork, HeaderCoverCapPx) }
    var appleCoverFailed by remember(appleCover) { mutableStateOf(false) }
    val cover = appleCover.takeIf { it.isNotEmpty() && !appleCoverFailed }
        ?: fallbackCover.takeUnless { loading }.orEmpty()
    var seed by remember(cover) { mutableStateOf(palette.cached(cover)) }
    LaunchedEffect(cover) { seed = palette.seed(cover) }
    val baseColors = MaterialTheme.colors
    val background by animateColorAsState(
        seed?.primaryTone(BgToneDark)?.let(::Color) ?: baseColors.elevatedPageBackground,
        tween(300), label = "artistDetailsBackground",
    )
    val content = seed?.primaryTone(100)?.let(::Color) ?: baseColors.content
    val backBackground by animatePremultipliedColorAsState(
        seed?.primaryTone(CircleToneDark.toInt())?.let(::Color) ?: baseColors.iconButtonBackground,
        tween(500), label = "artistDetailsBackBackground",
    )
    val backTint by animateColorAsState(
        seed?.primaryTone(CircleIconToneDark.toInt())?.let(::Color) ?: baseColors.onIconButton,
        tween(500), label = "artistDetailsBackTint",
    )
    val contentVariant by animateColorAsState(
        seed?.primaryTone(VariantToneDark.toInt())?.let(::Color) ?: baseColors.contentVariant,
        tween(300), label = "artistDetailsVariant",
    )
    val colors = baseColors.copy(
        pageBackground = background,
        elevatedPageBackground = background,
        content = content,
        contentVariant = contentVariant,
        primary = content,
        scrimNormal = content.copy(alpha = .1f),
    )
    val biography = remember(profile?.biography, fallbackDescription, loading) {
        when {
            loading -> AnnotatedString("")
            !profile?.biography.isNullOrBlank() -> decodeRichAppleAlbumDescription(profile.biography)
            else -> AnnotatedString(fallbackDescription.trim())
        }
    }
    val listState = rememberLazyListState()
    val controlsBottom = 72.dp
    val bottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues()
        .calculateBottomPadding() + 24.dp
    val width = LocalWindowInfo.current.containerDpSize.width
    val scrolled by listState.isScrolledPast(width * 0.8f)
    val shadeAlpha = rememberTopShadeAlpha(scrolled)
    val title = profile?.name?.takeIf(String::isNotBlank) ?: request.name
    val lastSection = when {
        !loading && failed -> "status"
        biography.isNotEmpty() -> "biography"
        !profile?.genres.isNullOrEmpty() -> "genres"
        !profile?.origin.isNullOrBlank() -> "origin"
        !profile?.bornOrFormed.isNullOrBlank() -> "date"
        followDays != null -> "follow"
        else -> null
    }

    fun sectionTail(key: String) = if (key == lastSection) 0.dp else HeaderRise
    MaterialTheme(
        darkTheme = true,
        colors = colors,
        specs = MaterialTheme.specs,
        type = MaterialTheme.type
    ) {
        BottomSheet(onDismissed = onDismissed) { slideOut ->
            VerticalStack(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .listTopBlur(
                        height = controlsBottom + 12.dp,
                        radius = 16.dp,
                        background = rememberColorProducer(colors.elevatedPageBackground),
                        enabled = useListBlur,
                        progress = { shadeAlpha.value },
                    )
                    .progressiveTopBlur(
                        height = controlsBottom,
                        radius = 16.dp,
                        inputScale = BlurInputScale.Fixed(1 / 3f),
                        enabled = blurEnabled && !useListBlur,
                        alpha = { shadeAlpha.value },
                    )
                    .testTag("artist-details-sheet"),
                contentPadding = PaddingValues(bottom = bottom),
                // Negative spacing preserves the visible overlap in lazy-list measurement.
                // Later sections compensate with trailing padding so only the header overlaps.
                verticalArrangement = Arrangement.spacedBy(-HeaderRise),
                scrollIndicator = ScrollIndicatorSpec(
                    startPadding = controlsBottom,
                    endPadding = bottom
                ),
            ) {
                item(key = "artist-details-header") {
                    val overscrollVisual = LocalOverscrollVisualOffset.current
                    Box(
                        Modifier
                            .animateItem(tween(200), null, tween(200))
                            .fillMaxWidth()
                            .height(width + HeaderRise)
                    ) {
                        HeaderCoverImage(
                            url = cover,
                            widthDp = width.value.toInt(),
                            memoryCover = false,
                            onError = { if (cover == appleCover) appleCoverFailed = true },
                            crossfadeFromMemory = true,
                            modifier = Modifier
                                .graphicsLayer {
                                    val offset =
                                        overscrollVisual?.visualOffset?.y?.coerceAtLeast(0f) ?: 0f
                                    val scale = 1f + offset / size.height.coerceAtLeast(1f)
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = TransformOrigin(.5f, 1f)
                                }
                                .fillMaxSize(),
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(HeaderRise * HeaderGradientRiseMultiplier)
                                .headerCoverGradient(rememberColorProducer(background)),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(width),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.type.largeTitleEmphasized,
                                color = content,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            )
                        }
                    }
                }
                followDays?.let { days ->
                    item(key = "artist-details-follow") {
                        ArtistDetailField(
                            label = "关注时长",
                            value = "$days 天",
                            modifier = Modifier
                                .animateItem(tween(200), null, tween(200))
                                .padding(bottom = sectionTail("follow")),
                        )
                    }
                }
                profile?.bornOrFormed?.takeIf(String::isNotBlank)?.let { value ->
                    item(key = "artist-details-date") {
                        ArtistDetailField(
                            label = if (profile.isGroup) "成立时间" else "生日",
                            value = value,
                            modifier = Modifier
                                .animateItem(tween(200), null, tween(200))
                                .padding(bottom = sectionTail("date")),
                        )
                    }
                }
                profile?.origin?.takeIf(String::isNotBlank)?.let { value ->
                    item(key = "artist-details-origin") {
                        ArtistDetailField(
                            label = if (profile.isGroup) "成立地" else "家乡",
                            value = value,
                            modifier = Modifier
                                .animateItem(tween(200), null, tween(200))
                                .padding(bottom = sectionTail("origin")),
                        )
                    }
                }
                profile?.genres?.takeIf(List<String>::isNotEmpty)?.let { genres ->
                    item(key = "artist-details-genres") {
                        Column(
                            modifier = Modifier
                                .animateItem(tween(200), null, tween(200))
                                .padding(bottom = sectionTail("genres"))
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(top = 24.dp)
                        ) {
                            Text(
                                "类型",
                                style = MaterialTheme.type.body,
                                color = contentVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            VGap(8.dp)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                genres.forEach { genre ->
                                    Text(
                                        text = genre,
                                        style = MaterialTheme.type.bodyEmphasized,
                                        color = content,
                                        modifier = Modifier
                                            .background(
                                                contentVariant.copy(alpha = .25f),
                                                Capsule()
                                            )
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (biography.isNotEmpty()) item(key = "artist-details-biography") {
                    Column(
                        Modifier
                            .animateItem(tween(200), null, tween(200))
                            .padding(bottom = sectionTail("biography"))
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(top = 36.dp)
                    ) {
                        Text("简介", style = MaterialTheme.type.title3Emphasized, color = content)
                        VGap(12.dp)
                        Text(
                            biography,
                            style = MaterialTheme.type.body.copy(lineHeight = 22.sp),
                            color = contentVariant
                        )
                    }
                }
                if (!loading && failed) item(key = "artist-details-status") {
                    LoadFailure(
                        onRetry = { attempt++ },
                        color = contentVariant,
                        modifier = Modifier
                            .animateItem(tween(200), null, tween(200))
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = shadeAlpha.value
                    }
            ) {
                ModalTopBarShade(visible = true)
            }
            ModalTopBar(
                leading = {
                    CircleIconButton(
                        iconRes = R.drawable.chevron_left_nav,
                        label = "返回",
                        background = backBackground,
                        tint = backTint,
                        onClick = slideOut,
                    )
                },
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

@Composable
private fun ArtistDetailField(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 24.dp)
    ) {
        Text(label, style = MaterialTheme.type.body, color = MaterialTheme.colors.contentVariant)
        VGap(4.dp)
        Text(value, style = MaterialTheme.type.bodyEmphasized, color = MaterialTheme.colors.content)
    }
}
