package com.nevoit.cirro.backend.native

import com.nevoit.cirro.data.QrCheckStatus
import com.nevoit.cirro.data.RadioOpening
import com.nevoit.cirro.data.model.AlbumMetadata
import com.nevoit.cirro.data.model.ArtistVideo
import com.nevoit.cirro.data.model.AudioQuality
import com.nevoit.cirro.data.model.CollectionDetail
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.DiscoveryPage
import com.nevoit.cirro.data.model.DiscoveryReleases
import com.nevoit.cirro.data.model.DisplayPage
import com.nevoit.cirro.data.model.DisplayPageKeys
import com.nevoit.cirro.data.model.DisplayList
import com.nevoit.cirro.data.model.HomeBlock
import com.nevoit.cirro.data.model.LibraryCollection
import com.nevoit.cirro.data.model.LibraryTrack
import com.nevoit.cirro.data.model.MemoryPlaylists
import com.nevoit.cirro.data.model.MusicGenre
import com.nevoit.cirro.data.model.MusicGenreContent
import com.nevoit.cirro.data.model.MusicGenreDetail
import com.nevoit.cirro.data.model.MusicGenrePage
import com.nevoit.cirro.data.model.Playlist
import com.nevoit.cirro.data.model.Ranking
import com.nevoit.cirro.data.model.RecentSong
import com.nevoit.cirro.data.model.SearchBrowsePage
import com.nevoit.cirro.data.model.SearchCandidates
import com.nevoit.cirro.data.model.SearchResultsPage
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.SongAudio
import com.nevoit.cirro.data.model.SongQualityInfo
import com.nevoit.cirro.data.model.UserProfile
import com.nevoit.cirro.backend.MusicBackend
import com.nevoit.cirro.data.NcmBridge
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.encodeToJsonElement

// JNI 单例只在方法调用时访问，构造后端及解析依赖不能提前加载原生库。
internal object NativeMusicBackend : MusicBackend {
    override fun searchConfiguration() = NativeSearchConfiguration

    override fun mvUrl(id: Long): Result<String> = NcmBridge.mvUrl(id)
    override fun mvMetadata(id: Long) = NcmBridge.mvMetadata(id)
    override fun setMvSubscribed(id: Long, subscribed: Boolean) = NcmBridge.setMvSubscribed(id, subscribed)

    override fun searchCandidates(keywords: String): Result<Pair<SearchCandidates, Boolean>> =
        NcmBridge.searchCandidates(keywords)

    override fun searchResults(keywords: String, type: String, offset: Int, cursor: String?): Result<SearchResultsPage> =
        NcmBridge.searchResults(keywords, type.ifEmpty { NativeSearchConfiguration.option(com.nevoit.cirro.data.model.SearchResultKind.BEST).queryType }, offset, cursor)

    override fun searchBrowse(widthDp: Float, heightDp: Float, cursor: String?): Result<SearchBrowsePage> =
        NcmBridge.searchBrowse(widthDp, heightDp, cursor)

    override fun musicGenres(): Result<List<MusicGenre>> =
        NcmBridge.musicGenres()

    override fun searchHomeGenres() = NcmBridge.searchHomeGenres()

    override fun musicGenreDetail(id: Long): Result<MusicGenreDetail> =
        NcmBridge.musicGenreDetail(id)

    override fun genreContent(genre: MusicGenre) = nativeContentFlow(
        prepare = { NcmBridge.contentPlan(buildJsonObject {
            put("kind", "genre"); put("genre", Json.encodeToJsonElement(genre))
        }) },
        load = NcmBridge::contentUpdate,
    )

    override fun contentBlock(key: String) = NcmBridge.contentBlock(key)

    override fun musicGenrePage(id: Long, content: MusicGenreContent, cursor: Long, size: Int, sort: Int): Result<MusicGenrePage> =
        NcmBridge.musicGenrePage(id, content, cursor, size, sort)

    override fun qrKey(): Result<String> =
        NcmBridge.qrKey()

    override fun qrCreate(key: String): Result<String> =
        NcmBridge.qrCreate(key)

    override fun qrCheck(key: String): Result<QrCheckStatus> =
        NcmBridge.qrCheck(key)

    override fun setCookie(cookie: String): Boolean =
        NcmBridge.setCookie(cookie)

    override fun clearCookie(): Unit =
        NcmBridge.clearCookie()

    override fun loginStatus(): Result<UserProfile?> =
        NcmBridge.loginStatus()

    override fun songUrl(id: Long, level: String): Result<SongAudio> =
        NcmBridge.songUrl(id, level)

    override fun songQuality(id: Long): Result<SongQualityInfo> =
        NcmBridge.songQuality(id)

    override fun songDetail(ids: List<Long>): Result<List<Song>> =
        NcmBridge.songDetail(ids)

    override fun recommendSongs(afresh: Boolean): Result<List<Song>> =
        NcmBridge.recommendSongs(afresh)

    override fun historyDailyDates(): Result<List<String>> =
        NcmBridge.historyDailyDates()

    override fun historyDailySongs(date: String): Result<List<Song>> =
        NcmBridge.historyDailySongs(date)

    override fun reduceRecommendation(id: Long): Result<Unit> =
        NcmBridge.reduceRecommendation(id)

    override fun recommendResource(): Result<List<Playlist>> =
        NcmBridge.recommendResource()

    override fun toplists(): Result<List<Ranking>> =
        NcmBridge.toplists()

    override fun homeBlocks(): Result<List<HomeBlock>> =
        NcmBridge.homeBlocks()

    override fun discoveryPage(widthDp: Float, heightDp: Float, continuation: String): Result<DiscoveryPage> =
        NcmBridge.discoveryPage(widthDp, heightDp, continuation)

    override fun discoveryContent(widthDp: Float, heightDp: Float) = nativeContentFlow(
        prepare = { NcmBridge.contentPlan(buildJsonObject {
            put("kind", "discovery"); put("widthDp", widthDp); put("heightDp", heightDp)
        }) },
        load = NcmBridge::contentUpdate,
    )

    override fun discoveryContentMore(continuation: String) = NcmBridge.discoveryContentMore(continuation)

    override fun discoveryReleases(): Result<DiscoveryReleases> =
        NcmBridge.discoveryReleases()

    override fun displayPage(key: String): Result<DisplayPage> = NcmBridge.displayPage(key)

    override fun displayPageItems(key: String, listKey: String, cursor: String): Result<DisplayList> =
        NcmBridge.displayPageItems(key, listKey, cursor)

    override fun memoryPlaylists(widthDp: Float, heightDp: Float, known: MemoryPlaylists?): Result<MemoryPlaylists> =
        NcmBridge.memoryPlaylists(widthDp, heightDp, known)

    override fun personalFm(): Result<List<Song>> =
        NcmBridge.personalFm()

    override fun radioOpening(userId: Long): Result<RadioOpening> =
        NcmBridge.radioOpening(userId)

    override fun radioNext(after: Long, played: Set<Long>): Result<List<Song>> =
        NcmBridge.radioNext(after, played)

    override fun weeklyTopSong(userId: Long): Result<Song> =
        NcmBridge.weeklyTopSong(userId)

    override fun songSimi(songId: Long, count: Int): Result<List<Song>> =
        NcmBridge.songSimi(songId, count)

    override fun playlistTracks(playlistId: Long, limit: Int, offset: Int): Result<List<Song>> =
        NcmBridge.playlistTracks(playlistId, limit, offset)

    override fun recentSongs(): Result<List<RecentSong>> =
        NcmBridge.recentSongs()

    override fun intelligenceSongs(id: Long, playlistId: Long, startId: Long): Result<List<Song>> =
        NcmBridge.intelligenceSongs(id, playlistId, startId)

    override fun likedPlaylistId(userId: Long): Result<Long> =
        NcmBridge.likedPlaylistId(userId)

    override fun albumMetadata(albumId: Long): Result<AlbumMetadata> =
        NcmBridge.albumMetadata(albumId)

    override fun scrobble(songId: Long, sourceId: String, timeSeconds: Long): Result<Boolean> =
        NcmBridge.scrobble(songId, sourceId, timeSeconds)

    override fun scrobbleStart(songId: Long, sourceId: String): Result<Boolean> =
        NcmBridge.scrobbleStart(songId, sourceId)

    override fun playlistDetail(id: Long): Result<CollectionInfo> =
        NcmBridge.playlistDetail(id)

    override fun albumDetail(id: Long): Result<CollectionDetail> =
        NcmBridge.albumDetail(id)

    override fun artistAlbums(id: Long): Result<List<CollectionInfo>> =
        NcmBridge.artistAlbums(id)

    override fun artistVideos(id: Long): Result<List<ArtistVideo>> =
        NcmBridge.artistVideos(id)

    override fun artistCover(id: Long): Result<String> =
        NcmBridge.artistCover(id)

    override fun similarSongs(id: Long): Result<List<Song>> =
        NcmBridge.similarSongs(id)

    override fun artistDetail(id: Long): Result<CollectionDetail> =
        NcmBridge.artistDetail(id)

    override fun artistFollowDays(id: Long): Result<Long?> =
        NcmBridge.artistFollowDays(id)

    override fun setCollectionSubscribed(kind: CollectionKind, id: Long, subscribe: Boolean): Result<Unit> =
        NcmBridge.setCollectionSubscribed(kind, id, subscribe)

    override fun likedSongIds(userId: Long): Result<Set<Long>> =
        NcmBridge.likedSongIds(userId)

    override fun setSongLiked(id: Long, userId: Long, liked: Boolean): Result<Unit> =
        NcmBridge.setSongLiked(id, userId, liked)

    override fun ownedPlaylists(userId: Long): Result<List<Playlist>> =
        NcmBridge.ownedPlaylists(userId)

    override fun addSongToPlaylist(songId: Long, playlistId: Long): Result<Unit> =
        NcmBridge.addSongToPlaylist(songId, playlistId)

    override fun libraryCollections(kind: CollectionKind, userId: Long): Result<List<LibraryCollection>> =
        NcmBridge.libraryCollections(kind, userId)

    override fun likedTracks(playlistId: Long): Result<List<LibraryTrack>> =
        NcmBridge.likedTracks(playlistId)

    override fun listenTogether(userId: Long, request: String): String =
        NcmBridge.listenTogether(userId, request)

    override fun listenTogetherDeviceId(userId: Long): String =
        NcmBridge.listenTogetherDeviceId(userId)

    override fun listenTogetherSongModels(songs: List<org.json.JSONObject>): List<Song> =
        NcmBridge.listenTogetherSongModels(songs)

    override fun listenTogetherProtocol(userId: Long, request: String): String =
        NcmBridge.listenTogetherProtocol(userId, request)

    override fun listenTogetherSongs(userId: Long, ids: String): String =
        NcmBridge.listenTogetherSongs(userId, ids)

    override fun listenTogetherRuntime(userId: Long, input: String): String =
        NcmBridge.listenTogetherRuntime(userId, input)
}
