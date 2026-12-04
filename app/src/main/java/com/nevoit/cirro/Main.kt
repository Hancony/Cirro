package com.nevoit.cirro

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.LibraryRepository
import com.nevoit.cirro.data.UiSettingsStore
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.MusicGenre
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.detail.ArtistDetailsRequest
import com.nevoit.cirro.detail.ArtistDetailsSheet
import com.nevoit.cirro.detail.ArtistRoute
import com.nevoit.cirro.detail.ArtistShelfRoute
import com.nevoit.cirro.detail.ArtistShelfSection
import com.nevoit.cirro.detail.CollectionDescriptionSheet
import com.nevoit.cirro.detail.CollectionRoute
import com.nevoit.cirro.detail.LocalOpenArtistDetails
import com.nevoit.cirro.detail.LocalOpenDescriptionSheet
import com.nevoit.cirro.detail.MusicGenreRoute
import com.nevoit.cirro.detail.MusicGenreShelf
import com.nevoit.cirro.detail.MusicGenreShelfRoute
import com.nevoit.cirro.explore.DiscoveryReleasesRoute
import com.nevoit.cirro.detail.DisplayPageRoute
import com.nevoit.cirro.home.OpenDisplayPage
import com.nevoit.cirro.explore.ExploreRoute
import com.nevoit.cirro.home.HomeRoute
import com.nevoit.cirro.home.OpenCollection
import com.nevoit.cirro.home.OpenCollectionFromCaller
import com.nevoit.cirro.home.OpenLibraryAlbum
import com.nevoit.cirro.library.LibraryAlbumsRoute
import com.nevoit.cirro.library.LibraryArtistsRoute
import com.nevoit.cirro.library.LibraryLikedSongsRoute
import com.nevoit.cirro.library.LibraryPlaylistsRoute
import com.nevoit.cirro.library.LibraryRoute
import com.nevoit.cirro.library.LibrarySongsRoute
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.cirro.palette.CoverSeed
import com.nevoit.cirro.playback.ListenTogetherInvitationEffect
import com.nevoit.cirro.playback.MiniPlayer
import com.nevoit.cirro.playback.MvVideoSource
import com.nevoit.cirro.playback.MvFullscreenPlayer
import com.nevoit.cirro.playback.rememberMvNavigationBarInsets
import com.nevoit.cirro.playback.tracedMvNavigationPadding
import com.nevoit.cirro.playback.PlaybackConnection
import com.nevoit.cirro.playback.PlayerLayer
import com.nevoit.cirro.playback.PlayerUiController
import com.nevoit.cirro.playback.PlayerUnderlay
import com.nevoit.cirro.playback.PreparePlayerArtwork
import com.nevoit.cirro.playback.UnderlayLifecycle
import com.nevoit.cirro.playback.pearmesh.memoryCoverPaletteKey
import com.nevoit.cirro.playback.pearmesh.prepareMemoryCoverPalette
import com.nevoit.cirro.playback.rememberPlayerExpansionState
import com.nevoit.cirro.search.SearchRoute
import com.nevoit.cirro.search.rememberSearchPresentation
import com.nevoit.cirro.settings.SettingsScreen
import com.nevoit.cirro.ui.AddToPlaylistRequest
import com.nevoit.cirro.ui.AddToPlaylistSheet
import com.nevoit.cirro.ui.BottomShade
import com.nevoit.cirro.ui.LocalOpenAddToPlaylistSheet
import com.nevoit.cirro.ui.LocalOpenSongCredits
import com.nevoit.cirro.ui.SongCreditsScreen
import com.nevoit.cirro.ui.StatusBarAppearance
import com.nevoit.material.clip.cornerMaskCover
import com.nevoit.material.core.animation.LocalContinuousTransitionsEnabled
import com.nevoit.material.core.component.BottomPopupMenuHost
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.component.ModalBottomDialogHost
import com.nevoit.material.core.component.NavigationBar
import com.nevoit.material.core.component.NavigationBarItem
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.navigation.CrossfadeNavContainer
import com.nevoit.material.navigation.NavigationCaller
import com.nevoit.material.navigation.NavigationHost
import com.nevoit.material.navigation.NavigationHostHandle
import com.nevoit.material.navigation.rememberNavigator
import com.nevoit.material.navigation.shape.deviceCornerShape
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.rememberPaletteColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.compose.koinInject

data class NavItem(
    val iconRes: Int,
    val label: String
)

enum class NavItems(val item: NavItem) {
    Home(NavItem(iconRes = R.drawable.home, label = "主页")),
    Explore(NavItem(iconRes = R.drawable.square_grid_2x2, label = "探索")),
    Library(NavItem(iconRes = R.drawable.music_note_square_stack, label = "资料库")),
    Search(NavItem(iconRes = R.drawable.magnifyingglass, label = "搜索")),
}

enum class MainDestinations {
    Home,
    Explore,
    Library,
    Search
}

// ---- 底栏 chrome 的固定 tone 档（封面种子的 primary 色带，HCT 明度 0–100）----
// 详情页在顶时底栏跟封面走：胶囊底 深色页 T98 / 浅色页 T94；指示器 深色页 T30 / 浅色页 T90。
// 图标跟自己坐的底拉开：激活图标在指示器上（深色页亮 T90 / 浅色页暗 T20），
// 未激活图标在胶囊上（深色页暗 T40 / 浅色页暗 T50）。标签页在顶时全跟主题。
internal const val BarToneDark = 12

internal const val BarToneLight = 98

internal const val MenuActionToneDark = 20

internal const val MenuActionToneLight = 95

private const val BarIndicatorToneDark = 20

private const val BarIndicatorToneLight = 90

private const val BarActiveIconToneDark = 90

private const val BarActiveIconToneLight = 30

private const val BarInactiveIconToneDark = 80

private const val BarInactiveIconToneLight = 40

// MiniPlayer 跟色时胶囊底与导航栏同色（BarTone*），文字/进度自己配档：
// 主文字 T10/T20、次级文字与进度条 T40/T50（都坐在胶囊上，跟底拉开）。
internal const val MiniContentToneDark = 90

internal const val MiniContentToneLight = 10

internal const val MiniVariantToneDark = 60

internal const val MiniVariantToneLight = 50

private const val MiniPrimaryToneDark = 80

private const val MiniPrimaryToneLight = 40

private const val PlayerUnderlayScale = 0.92f

/**
 * 导航目的地：默认页是底部标签页，往上推统一详情页。
 *
 * 必须可序列化——导航栈要用 JSON 存下来过进程重建（见 [rememberNavigator]）。
 */
@Serializable
sealed interface MainDestination {

    /** 标签页（主页/探索/资源库/搜索）+ 顶栏，整份就是导航的根页。 */
    @Serializable
    data object Tabs : MainDestination

    @Serializable
    data object LibraryLikedSongs : MainDestination

    @Serializable
    data object LibraryPlaylists : MainDestination

    @Serializable
    data object LibraryArtists : MainDestination

    @Serializable
    data object LibraryAlbums : MainDestination

    @Serializable
    data object LibrarySongs : MainDestination

    @Serializable
    data class SongCredits(val song: Song) : MainDestination

    @Serializable
    data class Genre(val genre: MusicGenre) : MainDestination

    @Serializable
    data class GenreSongs(val id: Long, val name: String) : MainDestination

    @Serializable
    data class GenreShelf(val id: Long, val name: String, val shelf: MusicGenreShelf) :
        MainDestination

    @Serializable
    data class DiscoveryReleases(val albums: Boolean) : MainDestination

    @Serializable
    data class DisplayPage(val key: String, val titleHint: String = "") : MainDestination

    /**
     * 统一详情页（歌单 / 专辑 / 每日推荐）。
     *
     * [titleHint] 是入口卡上**已经清洗过**的显示名——雷达歌单接口里的名字是
     * 「推荐语|雷达名」拼死的一串，直接拿来当详情页标题会带脏东西，所以让首页把
     * 干净的名字捎过来；没有 hint 就退回详情接口的原始标题。
     */
    @Serializable
    data class Collection(
        val kind: CollectionKind,
        val id: Long,
        val titleHint: String = "",
        // 入口处的封面串：取色缓存按整串 URL 做 key，用它才保证第一帧命中
        val coverHint: String = "",
        val libraryAlbum: Boolean = false,
        val authorHint: String = "",
        val memoryCover: Boolean = false,
        val explicitHint: Boolean = false,
    ) : MainDestination

    /**
     * 艺人页某一块的「全部」页：歌曲排行 / 专辑 / 单曲与EP / 音乐视频。
     *
     * [artistName] 从艺人页带过来，当页头那行小字。
     */
    @Serializable
    data class ArtistShelf(
        val artistId: Long,
        val section: ArtistShelfSection,
        val artistName: String = "",
    ) : MainDestination
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.Main() {
    val navigator = rememberNavigator<MainDestination>(MainDestination.Tabs)
    var hostHandle by remember { mutableStateOf<NavigationHostHandle?>(null) }
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    val accountRepository = koinInject<AccountRepository>()
    val playbackConnection = koinInject<PlaybackConnection>()
    val playerUi = koinInject<PlayerUiController>()
    val uiSettings = koinInject<UiSettingsStore>()
    val continuousTransitionsEnabled by uiSettings.continuousTransitionsEnabled.collectAsState()
    val vinylArtworkEnabled by uiSettings.vinylArtworkEnabled.collectAsState()
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var descriptionSheetText by rememberSaveable { mutableStateOf<String?>(null) }
    var descriptionSheetHtml by rememberSaveable { mutableStateOf<String?>(null) }
    var artistDetailsJson by rememberSaveable { mutableStateOf<String?>(null) }
    var addToPlaylistRequest by remember { mutableStateOf<AddToPlaylistRequest?>(null) }
    val sheetOpen = settingsOpen || descriptionSheetText != null || artistDetailsJson != null ||
            addToPlaylistRequest != null
    var playerDestination by remember { mutableStateOf<MainDestination?>(null) }
    val session by accountRepository.session.collectAsState()

    val hasSong by remember(playbackConnection) {
        playbackConnection.state.map { it.song != null }.distinctUntilChanged()
    }.collectAsState(initial = remember { playbackConnection.state.value.song != null })

    // 底栏 chrome：详情页（Collection）在导航顶上时跟封面种子走，否则跟主题。
    // seed 用 produceState 异步取——缓存命中第一帧就有（首页预取过）；没命中则取完自动
    // 刷新底栏，顺带给详情页暖了取色缓存。navigator.current 是 snapshot state，
    // 进出详情页这里自动重算。
    val palette = koinInject<CoverPalette>()
    val memoryCoverContext = LocalContext.current
    val memoryNavigationScope = rememberCoroutineScope()
    // 🔴 「喜爱歌曲」是资料库的子页：歌单详情在它**内部**渲染，不走 MainDestination.Collection，
    // 所以拿不到入口处的 coverHint，底栏就会掉回主题色（页面自己有颜色，底栏没有）。
    // 这里直接盯资料库快照里第一首歌的封面 —— 跟详情页内部用的是同一个来源，资料库加载完底栏自己会跟上。
    // 只订阅这一张图：喜欢状态之类的其它快照变化不会惊动底栏。
    val libraryRepository = koinInject<LibraryRepository>()
    val likedCover by produceState<String?>(initialValue = null) {
        libraryRepository.snapshot
            .map { it?.likedSongs?.firstOrNull()?.cover }
            .distinctUntilChanged()
            .collect { value = it }
    }
    val pagePaletteSeeds = remember { mutableStateMapOf<Long, CoverSeed?>() }
    val pageStatusBarIcons = remember { mutableStateMapOf<Long, Boolean>() }
    LaunchedEffect(navigator.backStack) {
        val retainedIds = navigator.backStack.map { it.id }.toSet()
        pagePaletteSeeds.keys.retainAll(retainedIds)
        pageStatusBarIcons.keys.retainAll(retainedIds)
    }
    val currentEntry = navigator.current
    val coverHint = when (val destination = currentEntry.destination) {
        is MainDestination.Collection -> if (destination.memoryCover) {
            memoryCoverPaletteKey(memoryCoverContext, destination.coverHint)
        } else destination.coverHint

        MainDestination.LibraryLikedSongs -> likedCover
        else -> null
    }
    val hintedBarSeed by key(coverHint) {
        produceState<CoverSeed?>(initialValue = coverHint?.let { palette.cached(it) }) {
            value = coverHint?.let { palette.seed(it) }
        }
    }
    // 常驻 chrome 在导航树外，需要跟艺人页独立的深色主题同步。
    val artistPage =
        (currentEntry.destination as? MainDestination.Collection)?.kind == CollectionKind.ARTIST
    // null 也表示页内的实际状态，不能重新拿入口封面的旧颜色覆盖它。
    val barSeed = if (pagePaletteSeeds.containsKey(currentEntry.id)) {
        pagePaletteSeeds[currentEntry.id]
    } else hintedBarSeed
    val barDark = artistPage || barSeed?.dark == true || MaterialTheme.darkTheme
    val barColors = if (artistPage && !MaterialTheme.darkTheme) {
        rememberPaletteColors(darkTheme = true)
    } else MaterialTheme.colors

    fun barTone(darkTone: Int, lightTone: Int): Color? =
        barSeed?.primaryTone(if (barDark) darkTone else lightTone)?.let(::Color)

    // 这几个颜色都是动画态（进出详情页 400ms 过渡）。这里刻意不用 by 读出值——一旦在组合期
    // 读，Main 每帧重组一次，连带 MiniPlayer、底栏和它们底下的整棵树。留着 State，下面用
    // rememberColorProducer 包成 producer 传下去，读取发生在各自的 draw 阶段。
    val barContainerColor = animateColorAsState(
        targetValue = barTone(BarToneDark, BarToneLight)
            ?: barColors.cardBackground,
        animationSpec = tween(durationMillis = 400),
        label = "barContainer",
    )
    // 弹出菜单是浮起来的一层，默认底色走 elevatedCardBackground（深色下比卡片再亮一档）；
    // 有封面种子时仍吃底栏那档 tone。
    val menuContainerColor = animateColorAsState(
        targetValue = barTone(BarToneDark, BarToneLight)
            ?: barColors.elevatedCardBackground,
        animationSpec = tween(durationMillis = 400),
        label = "menuContainer",
    )
    // 菜单顶部三颗按钮：底色/前景都跟背景走，有种子时按 tone 档拉开。
    val menuActionContainerColor = animateColorAsState(
        targetValue = barTone(MenuActionToneDark, MenuActionToneLight)
            ?: barColors.menuActionBackground,
        animationSpec = tween(durationMillis = 400),
        label = "menuActionContainer",
    )
    val menuActionContentColor = animateColorAsState(
        targetValue = barTone(MiniContentToneDark, MiniContentToneLight)
            ?: barColors.onMenuAction,
        animationSpec = tween(durationMillis = 400),
        label = "menuActionContent",
    )
    val barIndicatorColor = animateColorAsState(
        targetValue = barTone(BarIndicatorToneDark, BarIndicatorToneLight)
            ?: barColors.navigationBarIndicator,
        animationSpec = tween(durationMillis = 400),
        label = "barIndicator",
    )
    val barActiveIconColor = animateColorAsState(
        targetValue = barTone(BarActiveIconToneDark, BarActiveIconToneLight)
            ?: barColors.onNavigationBarIndicator,
        animationSpec = tween(durationMillis = 400),
        label = "barActiveIcon",
    )
    val barInactiveIconColor = animateColorAsState(
        targetValue = barTone(BarInactiveIconToneDark, BarInactiveIconToneLight)
            ?: barColors.navigationBarInactiveIcon,
        animationSpec = tween(durationMillis = 400),
        label = "barInactiveIcon",
    )

    val miniContentColor = animateColorAsState(
        targetValue = barTone(MiniContentToneDark, MiniContentToneLight)
            ?: barColors.content,
        animationSpec = tween(durationMillis = 400),
        label = "miniContent",
    )
    val miniVariantColor = animateColorAsState(
        targetValue = barTone(MiniVariantToneDark, MiniVariantToneLight)
            ?: barColors.contentVariant,
        animationSpec = tween(durationMillis = 400),
        label = "miniVariant",
    )
    val miniPrimaryColor = animateColorAsState(
        targetValue = barTone(MiniPrimaryToneDark, MiniPrimaryToneLight)
            ?: barColors.primary,
        animationSpec = tween(durationMillis = 400),
        label = "miniPrimary",
    )

    val navigationPageShape = deviceCornerShape()
    val playerExpansion = rememberPlayerExpansionState(
        playerUi,
        rememberColorProducer(barContainerColor),
    )
    val playerNavigationInsets = rememberMvNavigationBarInsets(playerExpansion.mvVideoArtwork.fullscreen)
    PreparePlayerArtwork(playerExpansion, playbackConnection, vinylEnabled = vinylArtworkEnabled)
    StatusBarAppearance(
        darkIcons = pageStatusBarIcons[currentEntry.id] ?: !isSystemInDarkTheme(),
        player = playerExpansion,
    )
    val underlayScale = remember(playerExpansion, playerUi) {
        {
            val progress =
                if (playerExpansion.ownsVisual) playerExpansion.progress.coerceIn(0f, 1f) else 0f
            1f - (1f - PlayerUnderlayScale) * progress
        }
    }
    val clipUnderlay by remember(underlayScale) {
        derivedStateOf { underlayScale() < 1f }
    }
    val playerUnderlay = remember(underlayScale, navigationPageShape, clipUnderlay, playerUi) {
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                // Resolve child clips at page size before scaling the composed page.
                compositingStrategy = if (playerUi.present) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
                val scale = underlayScale()
                scaleX = scale
                scaleY = scale
            }
            .cornerMaskCover(
                shape = navigationPageShape,
                color = Color.Black,
                enabled = clipUnderlay
            )
    }
    RequestNotificationPermissionOnce()

    CompositionLocalProvider(
        LocalContinuousTransitionsEnabled provides continuousTransitionsEnabled,
        LocalOpenAddToPlaylistSheet provides { request -> addToPlaylistRequest = request },
        LocalOpenDescriptionSheet provides { text, html ->
            descriptionSheetHtml = html
            descriptionSheetText = text
        },
        LocalOpenArtistDetails provides { request ->
            artistDetailsJson = Json.encodeToString(request)
        },
        LocalOpenSongCredits provides { song ->
            playerDestination = MainDestination.SongCredits(song)
            if (playerUi.present) playerUi.close()
        },
    ) {
        BottomPopupMenuHost(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    if (!playerUi.isExpanded && underlayScale() < 1f) drawRect(Color.Black)
                },
            containerColor = rememberColorProducer(menuContainerColor),
            contentColor = rememberColorProducer(miniContentColor),
            contentVariantColor = rememberColorProducer(miniVariantColor),
            actionContainerColor = rememberColorProducer(menuActionContainerColor),
            actionContentColor = rememberColorProducer(menuActionContentColor),
        ) {
            ModalBottomDialogHost {
                // Sheet state stays present until its exit animation completes; retain the paused underlay until then.
                UnderlayLifecycle(paused = sheetOpen) {
                    MvVideoSource(playbackConnection, playerExpansion.mvVideoArtwork)
                    PlayerUnderlay(
                        sleeping = playerUi.isExpanded,
                        modifier = playerUnderlay,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned(playerExpansion::onUnderlayPositioned)
                        ) {
                            NavigationHost(
                                navigator = navigator,
                                callerUnderlayScale = PlayerUnderlayScale,
                                transitionBackground = MaterialTheme.colors.pageBackground,
                                onHostReady = { hostHandle = it },
                            ) {
                                val statusBarPageId = entry.id
                                if (entry.id == navigator.current.id) {
                                    LaunchedEffect(playerDestination) {
                                        playerDestination?.let {
                                            playerDestination = null
                                            navigate(it)
                                        }
                                    }
                                }
                                val onStatusBarAppearanceChanged =
                                    remember(statusBarPageId, navigator) {
                                        { darkIcons: Boolean? ->
                                            if (navigator.backStack.any { it.id == statusBarPageId }) {
                                                if (darkIcons == null) pageStatusBarIcons.remove(
                                                    statusBarPageId
                                                )
                                                else pageStatusBarIcons[statusBarPageId] = darkIcons
                                            }
                                            Unit
                                        }
                                    }
                                val onPagePaletteChanged = remember(statusBarPageId, navigator) {
                                    { seed: CoverSeed? ->
                                        if (navigator.backStack.any { it.id == statusBarPageId }) {
                                            pagePaletteSeeds[statusBarPageId] = seed
                                        }
                                        Unit
                                    }
                                }
                                val openCollectionFromCaller: OpenCollectionFromCaller =
                                    { kind, id, title, cover, author, caller, explicitHint ->
                                        navigate(
                                            MainDestination.Collection(
                                                kind,
                                                id,
                                                title,
                                                cover,
                                                authorHint = author,
                                                explicitHint = explicitHint
                                            ),
                                            caller,
                                        )
                                    }
                                val openLibraryAlbumFromCaller: OpenCollectionFromCaller =
                                    { _, id, title, cover, author, caller, explicitHint ->
                                        navigate(
                                            MainDestination.Collection(
                                                CollectionKind.ALBUM,
                                                id,
                                                title,
                                                cover,
                                                libraryAlbum = true,
                                                authorHint = author,
                                                explicitHint = explicitHint,
                                            ),
                                            caller,
                                        )
                                    }
                                when (val destination = destination) {
                                    MainDestination.Tabs -> Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(MaterialTheme.colors.pageBackground),
                                    ) {
                                        MainTabs(
                                            session = session,
                                            selectedIndex = selectedIndex,
                                            onOpenMemoryPlaylist = { kind, id, title, cover, author, caller, explicitHint ->
                                                val origin = navigator.current.id
                                                memoryNavigationScope.launch {
                                                    prepareMemoryCoverPalette(
                                                        memoryCoverContext,
                                                        cover,
                                                        palette
                                                    )
                                                    if (navigator.current.id == origin) navigate(
                                                        MainDestination.Collection(
                                                            kind,
                                                            id,
                                                            title,
                                                            cover,
                                                            authorHint = author,
                                                            memoryCover = true,
                                                            explicitHint = explicitHint,
                                                        ),
                                                        caller,
                                                    )
                                                }
                                            },
                                            onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                                navigate(
                                                    MainDestination.Collection(
                                                        kind,
                                                        id,
                                                        titleHint,
                                                        coverHint,
                                                        authorHint = authorHint,
                                                        explicitHint = explicitHint
                                                    )
                                                )
                                            },
                                            onOpenCard = openCollectionFromCaller,
                                            onOpenDisplayPage = { key, title -> navigate(MainDestination.DisplayPage(key, title)) },
                                            onOpenLibraryAlbumCard = openLibraryAlbumFromCaller,
                                            onOpenLibraryAlbum = { id, title, cover, author, explicitHint ->
                                                navigate(
                                                    MainDestination.Collection(
                                                        CollectionKind.ALBUM,
                                                        id,
                                                        title,
                                                        cover,
                                                        libraryAlbum = true,
                                                        authorHint = author,
                                                        explicitHint = explicitHint
                                                    )
                                                )
                                            },
                                            onOpenLibraryLikedSongs = { navigate(MainDestination.LibraryLikedSongs) },
                                            onOpenLibraryPlaylists = { navigate(MainDestination.LibraryPlaylists) },
                                            onOpenLibraryArtists = { navigate(MainDestination.LibraryArtists) },
                                            onOpenLibraryAlbums = { navigate(MainDestination.LibraryAlbums) },
                                            onOpenLibrarySongs = { navigate(MainDestination.LibrarySongs) },
                                            onOpenGenre = { genre, caller ->
                                                navigate(
                                                    MainDestination.Genre(genre),
                                                    caller
                                                )
                                            },
                                            onOpenSettings = { settingsOpen = true },
                                        )
                                    }

                                    MainDestination.LibraryLikedSongs -> LibraryLikedSongsRoute(
                                        session = session,
                                        onBack = ::back,
                                        onStatusBarAppearanceChanged = onStatusBarAppearanceChanged,
                                        onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind,
                                                    id,
                                                    titleHint,
                                                    coverHint,
                                                    authorHint = authorHint,
                                                    explicitHint = explicitHint
                                                )
                                            )
                                        },
                                    )

                                    MainDestination.LibraryPlaylists -> LibraryPlaylistsRoute(
                                        session = session,
                                        onBack = ::back,
                                        onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind,
                                                    id,
                                                    titleHint,
                                                    coverHint,
                                                    authorHint = authorHint,
                                                    explicitHint = explicitHint
                                                )
                                            )
                                        },
                                    )

                                    MainDestination.LibraryArtists -> LibraryArtistsRoute(
                                        session = session,
                                        onBack = ::back,
                                        onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind,
                                                    id,
                                                    titleHint,
                                                    coverHint,
                                                    authorHint = authorHint,
                                                    explicitHint = explicitHint
                                                )
                                            )
                                        },
                                    )

                                    MainDestination.LibraryAlbums -> LibraryAlbumsRoute(
                                        session = session,
                                        onBack = ::back,
                                        onOpenAlbumCard = openLibraryAlbumFromCaller,
                                        onOpenLibraryAlbum = { id, title, cover, author, explicitHint ->
                                            navigate(
                                                MainDestination.Collection(
                                                    CollectionKind.ALBUM,
                                                    id,
                                                    title,
                                                    cover,
                                                    libraryAlbum = true,
                                                    authorHint = author,
                                                    explicitHint = explicitHint
                                                )
                                            )
                                        },
                                    )

                                    MainDestination.LibrarySongs -> LibrarySongsRoute(
                                        session = session,
                                        onBack = ::back,
                                        onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind,
                                                    id,
                                                    titleHint,
                                                    coverHint,
                                                    authorHint = authorHint,
                                                    explicitHint = explicitHint
                                                )
                                            )
                                        },
                                    )

                                    is MainDestination.Collection -> {
                                        if (destination.kind == CollectionKind.ARTIST) {
                                            ArtistRoute(
                                                onOpenCard = openCollectionFromCaller,
                                                kind = destination.kind,
                                                id = destination.id,
                                                titleHint = destination.titleHint,
                                                coverHint = destination.coverHint,
                                                authorHint = destination.authorHint,
                                                onStatusBarAppearanceChanged = onStatusBarAppearanceChanged,
                                                onBack = ::back,
                                                onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                                    navigate(
                                                        MainDestination.Collection(
                                                            kind,
                                                            id,
                                                            titleHint,
                                                            coverHint,
                                                            authorHint = authorHint,
                                                            explicitHint = explicitHint
                                                        )
                                                    )
                                                },
                                                onOpenShelf = { section, artistName ->
                                                    navigate(
                                                        MainDestination.ArtistShelf(
                                                            artistId = destination.id,
                                                            section = section,
                                                            artistName = artistName,
                                                        )
                                                    )
                                                },
                                                onPaletteChanged = onPagePaletteChanged,
                                            )
                                        } else {
                                            CollectionRoute(
                                                onPaletteChanged = onPagePaletteChanged,
                                                kind = destination.kind,
                                                onOpenCard = openCollectionFromCaller,
                                                id = destination.id,
                                                titleHint = destination.titleHint,
                                                coverHint = destination.coverHint,
                                                authorHint = destination.authorHint,
                                                libraryAlbum = destination.libraryAlbum,
                                                memoryCover = destination.memoryCover,
                                                explicitHint = destination.explicitHint,
                                                onStatusBarAppearanceChanged = onStatusBarAppearanceChanged,
                                                onBack = ::back,
                                                onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                                    navigate(
                                                        MainDestination.Collection(
                                                            kind,
                                                            id,
                                                            titleHint,
                                                            coverHint,
                                                            authorHint = authorHint,
                                                            explicitHint = explicitHint
                                                        )
                                                    )
                                                },
                                            )
                                        }
                                    }

                                    is MainDestination.Genre -> MusicGenreRoute(
                                        genre = destination.genre,
                                        onOpenGenre = { genre, caller ->
                                            navigate(
                                                MainDestination.Genre(
                                                    genre
                                                ), caller
                                            )
                                        },
                                        onOpenDisplayPage = { key, title -> navigate(MainDestination.DisplayPage(key, title)) },
                                        onOpenCollection = openCollectionFromCaller,
                                        onOpenCollectionPage = { kind, id, title, cover, author, explicit ->
                                            navigate(MainDestination.Collection(kind, id, title, cover, authorHint = author, explicitHint = explicit))
                                        },
                                        onBack = ::back,
                                    )

                                    is MainDestination.GenreSongs, is MainDestination.GenreShelf -> {
                                        val shelf =
                                            if (destination is MainDestination.GenreShelf) destination else {
                                                destination as MainDestination.GenreSongs
                                                MainDestination.GenreShelf(
                                                    destination.id,
                                                    destination.name,
                                                    MusicGenreShelf.Songs
                                                )
                                            }
                                        MusicGenreShelfRoute(
                                            id = shelf.id,
                                            name = shelf.name,
                                            shelf = shelf.shelf,
                                            onBack = ::back,
                                            onOpenCard = openCollectionFromCaller,
                                            onOpenCollection = { kind, id, title, cover, author, explicit ->
                                                navigate(
                                                    MainDestination.Collection(
                                                        kind,
                                                        id,
                                                        title,
                                                        cover,
                                                        authorHint = author,
                                                        explicitHint = explicit,
                                                    )
                                                )
                                            },
                                        )
                                    }

                                    is MainDestination.DiscoveryReleases -> DiscoveryReleasesRoute(
                                        albums = destination.albums,
                                        session = session,
                                        onBack = ::back,
                                        onOpenCard = openCollectionFromCaller,
                                        onOpenCollection = { kind, id, title, cover, author, explicit ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind,
                                                    id,
                                                    title,
                                                    cover,
                                                    authorHint = author,
                                                    explicitHint = explicit,
                                                )
                                            )
                                        },
                                    )

                                    is MainDestination.DisplayPage -> DisplayPageRoute(
                                        pageKey = destination.key,
                                        titleHint = destination.titleHint,
                                        session = session,
                                        onBack = ::back,
                                        onOpenCard = openCollectionFromCaller,
                                        onOpenCollection = { kind, id, title, cover, author, explicit ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind, id, title, cover,
                                                    authorHint = author,
                                                    explicitHint = explicit,
                                                )
                                            )
                                        },
                                    )

                                    is MainDestination.SongCredits -> SongCreditsScreen(
                                        song = destination.song,
                                        onBack = ::back,
                                        onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind,
                                                    id,
                                                    titleHint,
                                                    coverHint,
                                                    authorHint = authorHint,
                                                    explicitHint = explicitHint,
                                                )
                                            )
                                        },
                                    )

                                    is MainDestination.ArtistShelf -> ArtistShelfRoute(
                                        onOpenCard = openCollectionFromCaller,
                                        artistId = destination.artistId,
                                        artistName = destination.artistName,
                                        section = destination.section,
                                        onBack = ::back,
                                        onOpenCollection = { kind, id, titleHint, coverHint, authorHint, explicitHint ->
                                            navigate(
                                                MainDestination.Collection(
                                                    kind,
                                                    id,
                                                    titleHint,
                                                    coverHint,
                                                    authorHint = authorHint,
                                                    explicitHint = explicitHint
                                                )
                                            )
                                        },
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .tracedMvNavigationPadding("Main.navigation", playerExpansion.mvVideoArtwork.fullscreen, playerNavigationInsets)
                                    .padding(12.dp)
                                    .fillMaxWidth(),
                            ) {
                                if (hasSong) {
                                    MiniPlayer(
                                        stateFlow = playbackConnection.state,
                                        onClick = { playerUi.open() },
                                        onTogglePlay = { playbackConnection.togglePlayPause() },
                                        onSkipNext = { playbackConnection.skipToNext() },
                                        containerColor = rememberColorProducer(barContainerColor),
                                        contentColor = rememberColorProducer(miniContentColor),
                                        contentVariantColor = rememberColorProducer(miniVariantColor),
                                        progressColor = rememberColorProducer(miniPrimaryColor),
                                        expansion = playerExpansion,
                                        vinylEnabled = vinylArtworkEnabled,
                                        modifier = Modifier
                                            .fillMaxWidth(),
                                    )
                                    VGap()
                                }
                                NavigationBar(
                                    items = NavItems.entries.map { entry ->
                                        val icon = painterResource(entry.item.iconRes)
                                        NavigationBarItem(
                                            icon = icon,
                                            label = entry.item.label
                                        )
                                    },
                                    selectedIndex = selectedIndex,
                                    onSelect = { index ->
                                        val returnToCaller = index == selectedIndex
                                        selectedIndex = index
                                        // 详情页还盖在上面时点标签：切标签的同时把详情页收掉
                                        hostHandle?.closeToRoot(returnToCaller = returnToCaller)
                                    },
                                    containerColor = rememberColorProducer(barContainerColor),
                                    indicatorColor = rememberColorProducer(barIndicatorColor),
                                    activeIconColor = rememberColorProducer(barActiveIconColor),
                                    inactiveIconColor = rememberColorProducer(barInactiveIconColor),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    // 迷你条保留布局，绘制由播放页接管；底栏留在原位，由展开容器自然遮住。
                    PlayerLayer(
                        controller = playerUi,
                        connection = playbackConnection,
                        expansion = playerExpansion,
                        onOpenCollection = { kind, id, title, cover, author, explicitHint ->
                            playerDestination = MainDestination.Collection(
                                kind = kind,
                                id = id,
                                titleHint = title,
                                coverHint = cover,
                                authorHint = author,
                                explicitHint = explicitHint,
                            )
                            playerUi.close()
                        },
                    )
                    MvFullscreenPlayer(playbackConnection, playerExpansion.mvVideoArtwork)
                }

                // 账户面板盖住播放器和底栏，关闭动画结束后再移除。
                if (settingsOpen) {
                    UnderlayLifecycle(paused = descriptionSheetText != null || artistDetailsJson != null) {
                        SettingsScreen(onBack = { settingsOpen = false })
                    }
                }
                descriptionSheetText?.let { text ->
                    UnderlayLifecycle(paused = artistDetailsJson != null) {
                        CollectionDescriptionSheet(
                            text = text,
                            html = descriptionSheetHtml,
                            onDismissed = {
                                descriptionSheetText = null
                                descriptionSheetHtml = null
                            },
                        )
                    }
                }
                artistDetailsJson?.let { json ->
                    val request =
                        remember(json) { Json.decodeFromString<ArtistDetailsRequest>(json) }
                    ArtistDetailsSheet(
                        request = request,
                        onDismissed = { artistDetailsJson = null })
                }
                ListenTogetherInvitationEffect()
            }
        }
        addToPlaylistRequest?.let { request ->
            key(request) {
                AddToPlaylistSheet(request) {
                    if (addToPlaylistRequest === request) addToPlaylistRequest = null
                }
            }
        }
    }
}

/** 导航根页：底部标签页 + 顶栏。MiniPlayer 和底栏不在这儿——它们常驻在导航之外。 */
@Composable
private fun BoxScope.MainTabs(
    session: Session,
    selectedIndex: Int,
    onOpenCollection: OpenCollection,
    onOpenMemoryPlaylist: OpenCollectionFromCaller,
    onOpenCard: OpenCollectionFromCaller,
    onOpenDisplayPage: OpenDisplayPage,
    onOpenLibraryAlbum: OpenLibraryAlbum,
    onOpenLibraryAlbumCard: OpenCollectionFromCaller,
    onOpenLibraryLikedSongs: () -> Unit,
    onOpenLibraryPlaylists: () -> Unit,
    onOpenLibraryArtists: () -> Unit,
    onOpenLibraryAlbums: () -> Unit,
    onOpenLibrarySongs: () -> Unit,
    onOpenGenre: (MusicGenre, NavigationCaller) -> Unit,
    onOpenSettings: () -> Unit,
) {

    val profile by koinInject<AccountRepository>().profile.collectAsState()
    val searchBackend = koinInject<com.nevoit.cirro.backend.CirroBackend>()
    val searchConfiguration = remember(searchBackend) { searchBackend.music.searchConfiguration() }
    val search = rememberSearchPresentation(searchConfiguration)
    val searchSelected = selectedIndex == MainDestinations.Search.ordinal
    val searching = searchSelected && search.active
    val avatarNavigationAlpha = remember { Animatable(if (searchSelected) 0f else 1f) }
    LaunchedEffect(searchSelected) {
        avatarNavigationAlpha.animateTo(if (searchSelected) 0f else 1f, tween(200))
    }

    CrossfadeNavContainer(
        destination = MainDestinations.entries[selectedIndex],
        destinations = MainDestinations.entries,
        backgroundColor = MaterialTheme.colors.pageBackground,
    ) { destination ->
        when (destination) {
            MainDestinations.Home -> HomeRoute(
                session = session,
                onOpenCollection = onOpenCollection,
                onOpenMemoryCard = onOpenMemoryPlaylist,
                onOpenDisplayPage = onOpenDisplayPage,
                onOpenCard = onOpenCard,
            )

            MainDestinations.Explore -> ExploreRoute(
                session = session,
                visible = selectedIndex == MainDestinations.Explore.ordinal,
                onOpenCollection = onOpenCollection,
                onOpenCard = onOpenCard,
                onOpenDisplayPage = onOpenDisplayPage,
                onOpenGenre = onOpenGenre,
            )

            MainDestinations.Library -> LibraryRoute(
                session = session,
                onOpenAlbumCard = onOpenLibraryAlbumCard,
                onOpenLibraryAlbum = onOpenLibraryAlbum,
                onOpenLikedSongs = onOpenLibraryLikedSongs,
                onOpenPlaylists = onOpenLibraryPlaylists,
                onOpenArtists = onOpenLibraryArtists,
                onOpenAlbums = onOpenLibraryAlbums,
                onOpenSongs = onOpenLibrarySongs,
            )

            MainDestinations.Search -> SearchRoute(
                presentation = search,
                visible = selectedIndex == MainDestinations.Search.ordinal,
                onOpenCollection = onOpenCollection,
                onOpenLibraryAlbum = onOpenLibraryAlbum,
                onOpenGenre = onOpenGenre,
            )
        }
    }
    // 底部 shade 归页面自己画：标签页用主题底色，详情页进来换封面色
    BottomShade(color = MaterialTheme.colors.pageBackground)

    // top bar
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(12.dp)
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .graphicsLayer {
                    alpha = 1f - search.activationProgress.value.coerceIn(0f, 1f) *
                            (1f - avatarNavigationAlpha.value)
                }
                .clip(CircleShape)
                .size(48.dp)
                .background(MaterialTheme.colors.iconButtonBackground)
                .then(if (searching) Modifier.clearAndSetSemantics {} else Modifier.clickable(
                    onClick = onOpenSettings
                )),
            contentAlignment = Alignment.Center
        ) {
            val avatarUrl = profile?.avatarUrl
            if (avatarUrl.isNullOrEmpty()) {
                Icon(
                    painter = painterResource(R.drawable.person),
                    tint = MaterialTheme.colors.onIconButton,
                    contentDescription = "我的"
                )
            } else {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = "我的",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

@Composable
private fun RequestNotificationPermissionOnce() {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    LaunchedEffect(Unit) {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED

        if (needsPermission) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
