package com.nevoit.cirro.data

import com.nevoit.cirro.backend.CirroBackend

import com.nevoit.cirro.data.model.ArtistVideo
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionDetail
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.Playlist
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** 每日推荐在界面上叫什么。它没有接口来源，跟首页入口卡同一个写法。 */
private const val DailyTitle = "每日推荐"

/**
 * 统一详情页的内容仓库：专辑、单曲专辑、歌单、每日推荐共用一套入口。
 *
 * 桥接层是同步阻塞的（Rust 侧 `block_on`），所有方法都切到 IO。
 *
 * **进程内缓存**：详情信息按 `kind:id` 收在一张表里——从详情页返回再进来（同一天里）
 * 就是零请求瞬显；收藏状态切换成功后**立刻回写缓存**，再进来不会闪回旧状态。
 * 曲目不缓存（歌单内容会变），只有专辑的歌例外——它们跟着详情一起回来，
 * 顺手留在 [albumSongs] 里，同一次会话内的第二次取就是白拿。
 */
class CollectionRepository internal constructor(
    private val backend: CirroBackend,
    private val home: HomeRepository,
    private val account: AccountRepository,
) {

    private val infoCache = ConcurrentHashMap<String, CollectionInfo>()

    /** 专辑详情捎回来的歌，按专辑 id 分槽（专辑内容不变，缓存到换号为止）。 */
    private val albumSongs = ConcurrentHashMap<Long, List<Song>>()
    private val artistSongs = ConcurrentHashMap<Long, List<Song>>()
    private val historyDailySongs = ConcurrentHashMap<Pair<Long, Long>, List<Song>>()

    /**
     * 艺人作品 / 音乐视频，按艺人 id 分槽。
     *
     * 与 [artistSongs] 同一个尺度：一次会话里只拉一遍。视频那边原生层要替每条 MV 问一次直链
     * （一小时过期），退回再进不重拉是值得的——这一区现在还不能播，直链过期了也没人用。
     */
    private val artistWorks = ConcurrentHashMap<Long, List<CollectionInfo>>()
    private val artistVideosCache = ConcurrentHashMap<Long, List<ArtistVideo>>()

    data class Change(val userId: Long, val info: CollectionInfo, val subscribed: Boolean)
    private val _changes = MutableSharedFlow<Change>(extraBufferCapacity = 32)
    val changes = _changes.asSharedFlow()

    /** 详情头部信息。当天日推用 id=0，历史日推的 id 为日期的 epochDay。 */
    suspend fun info(kind: CollectionKind, id: Long): Result<CollectionInfo> =
        withContext(Dispatchers.IO) {
            if (kind == CollectionKind.DAILY && id != 0L) {
                return@withContext historyDailyInfo(id)
            }
            val key = "$kind:$id"
            infoCache[key]?.let { return@withContext Result.success(it) }

            val result = when (kind) {
                CollectionKind.PLAYLIST -> backend.music.playlistDetail(id)
                CollectionKind.ALBUM -> backend.music.albumDetail(id).map { it.info }
                CollectionKind.DAILY -> dailyInfo()
                CollectionKind.ARTIST -> backend.music.artistDetail(id)
                    .onSuccess { artistSongs[id] = it.songs }.map { it.info }
            }
            result.onSuccess { infoCache[key] = it }
        }

    /** 详情页的曲目。**必须在 [info] 之后调**——专辑的歌来自详情那次响应。 */
    suspend fun tracks(kind: CollectionKind, id: Long): Result<List<Song>> =
        withContext(Dispatchers.IO) {
            when (kind) {
                // 歌单曲目走首页仓库的同一条缓存管道（当天内有效），别另起炉灶
                CollectionKind.PLAYLIST -> home.playlistTracks(id, limit = 1000)
                CollectionKind.ALBUM ->
                    albumSongs[id]?.let { Result.success(it) }
                        ?: backend.music.albumDetail(id).onSuccess { albumSongs[id] = it.songs }
                            .map { it.songs }
                CollectionKind.DAILY -> if (id == 0L) home.dailySongs() else historyDailyTracks(id)
                CollectionKind.ARTIST -> artistSongs[id]?.let { Result.success(it) }
                    ?: backend.music.artistDetail(id).onSuccess { artistSongs[id] = it.songs }.map { it.songs }
            }
        }

    suspend fun artistAlbums(artistId: Long): Result<List<CollectionInfo>> =
        withContext(Dispatchers.IO) {
            artistWorks[artistId]?.let { return@withContext Result.success(it) }
            backend.music.artistAlbums(artistId).onSuccess { artistWorks[artistId] = it }
        }

    suspend fun artistFollowDays(artistId: Long): Result<Long?> = withContext(Dispatchers.IO) {
        val session = account.session.value as? Session.LoggedIn
            ?: return@withContext Result.success(null)
        if (session.profile.userId <= 0) return@withContext Result.success(null)
        backend.music.artistFollowDays(artistId).mapCatching { days ->
            check((account.session.value as? Session.LoggedIn)?.profile?.userId == session.profile.userId) {
                "登录账号已变化，请重试"
            }
            days
        }
    }

    /** 艺人页完整 MV 目录；播放地址由播放器按需解析。 */
    suspend fun artistVideos(artistId: Long): Result<List<ArtistVideo>> =
        withContext(Dispatchers.IO) {
            artistVideosCache[artistId]?.let { return@withContext Result.success(it) }
            backend.music.artistVideos(artistId).onSuccess { artistVideosCache[artistId] = it }
        }

    suspend fun similarSongs(songId: Long): Result<List<Song>> =
        withContext(Dispatchers.IO) { backend.music.similarSongs(songId) }

    // 换批一旦被服务端接收，离开页面也要完成缓存更新，避免消耗次数后仍显示旧内容。
    suspend fun refreshDaily(): Result<CollectionDetail> = withContext(NonCancellable + Dispatchers.IO) {
        home.dailySongs(afresh = true).map { songs ->
            val info = dailyInfo(0L, LocalDate.now(), songs)
            infoCache["${CollectionKind.DAILY}:0"] = info
            CollectionDetail(info, songs)
        }
    }

    suspend fun historyDailyCollections(): Result<List<CollectionInfo>> = withContext(Dispatchers.IO) {
        val session = account.session.value as? Session.LoggedIn
            ?: return@withContext Result.success(emptyList())
        if (session.profile.userId <= 0) return@withContext Result.success(emptyList())
        // 只使用服务端按会员权益下发的日期，不能自行补齐最近几天。
        backend.music.historyDailyDates().mapCatching { dates ->
            val days = dates.map(LocalDate::parse).distinct().sortedDescending()
            val collections = coroutineScope {
                days.map { date ->
                    async {
                        historyDailyInfo(date.toEpochDay()).getOrThrow().copy(
                            title = (if (date.year == LocalDate.now().year) "" else "${date.year}年") +
                                "${date.monthValue}月${date.dayOfMonth}日",
                            author = "",
                        )
                    }
                }.awaitAll()
            }
            check(account.session.value == session) { "登录账号已变化，请重试" }
            collections
        }
    }

    suspend fun albumType(albumId: Long): String = home.albumType(albumId)

    suspend fun albumMetadata(albumId: Long) = home.albumMetadata(albumId)

    /**
     * 收藏 / 取消收藏。成功后把缓存里的收藏状态一并改掉——界面上按钮立即翻面，
     * 下次进来也不会看到旧状态闪一下。
     */
    suspend fun setSubscribed(
        kind: CollectionKind,
        id: Long,
        subscribe: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val userId = (account.session.value as? Session.LoggedIn)?.profile?.userId ?: 0
        val result = backend.music.setCollectionSubscribed(kind, id, subscribe)
        result.onSuccess {
            val key = "$kind:$id"
            infoCache[key]?.let {
                infoCache[key] = it.copy(subscribed = subscribe)
                _changes.emit(Change(userId, it, subscribe))
            }
        }
    }

    fun updateLibrarySubscriptions(kind: CollectionKind, ids: Set<Long>) {
        infoCache.replaceAll { _, info ->
            if (info.kind == kind) info.copy(subscribed = info.id in ids) else info
        }
    }

    suspend fun ownedPlaylists(userId: Long): Result<List<Playlist>> =
        withContext(Dispatchers.IO) { backend.music.ownedPlaylists(userId) }

    suspend fun songMetadata(songId: Long): Result<Song> = withContext(Dispatchers.IO) {
        backend.music.songDetail(listOf(songId)).mapCatching { songs ->
            songs.firstOrNull { it.id == songId } ?: error("未找到歌曲资料")
        }
    }

    suspend fun addSongToPlaylist(songId: Long, playlistId: Long): Result<Unit> =
        withContext(NonCancellable + Dispatchers.IO) {
            backend.music.addSongToPlaylist(songId, playlistId).onSuccess {
                infoCache.remove("${CollectionKind.PLAYLIST}:$playlistId")
            }
        }

    /**
     * 每日推荐的头部信息：现拼的——标题写死，作者位放日期，封面借首曲专辑图。
     * 每日推荐不可收藏（没有可收藏的实体），[CollectionInfo.subscribed] 恒 false。
     */
    private suspend fun dailyInfo(): Result<CollectionInfo> = home.dailySongs().map { songs ->
        dailyInfo(0L, LocalDate.now(), songs)
    }

    private fun historyDailyInfo(id: Long): Result<CollectionInfo> =
        historyDailyTracks(id).mapCatching { songs ->
            dailyInfo(id, LocalDate.ofEpochDay(id), songs)
        }

    private fun historyDailyTracks(id: Long): Result<List<Song>> = runCatching {
        val owner = (account.session.value as? Session.LoggedIn)?.profile?.userId
            ?.takeIf { it > 0 } ?: error("请先登录")
        val key = owner to id
        historyDailySongs[key]?.let { return@runCatching it }
        val songs = backend.music.historyDailySongs(LocalDate.ofEpochDay(id).toString()).getOrThrow()
        check((account.session.value as? Session.LoggedIn)?.profile?.userId == owner) {
            "登录账号已变化，请重试"
        }
        historyDailySongs[key] = songs
        songs
    }

    private fun dailyInfo(id: Long, date: LocalDate, songs: List<Song>): CollectionInfo = CollectionInfo(
        kind = CollectionKind.DAILY,
        id = id,
        title = if (id == 0L) DailyTitle else "历史日推",
        author = "${date.monthValue}月${date.dayOfMonth}日 ${date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.CHINA)}",
        cover = songs.firstOrNull()?.cover.orEmpty(),
        trackCount = songs.size,
    )
}
