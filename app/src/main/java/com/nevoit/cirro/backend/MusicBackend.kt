package com.nevoit.cirro.backend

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
import com.nevoit.cirro.data.model.DisplayList
import com.nevoit.cirro.data.model.ContentPage
import com.nevoit.cirro.data.model.ContentBlock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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
import com.nevoit.cirro.data.model.SearchConfiguration
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.SongAudio
import com.nevoit.cirro.data.model.SongQualityInfo
import com.nevoit.cirro.data.model.UserProfile

internal interface MusicBackend {
    /** 静态能力声明；不得在这里访问网络、磁盘或初始化原生运行时。 */
    fun searchConfiguration(): SearchConfiguration

    fun searchCandidates(keywords: String): Result<Pair<SearchCandidates, Boolean>>

    fun searchResults(keywords: String, type: String = "", offset: Int = 0, cursor: String? = null): Result<SearchResultsPage>

    fun searchBrowse(widthDp: Float, heightDp: Float, cursor: String? = null): Result<SearchBrowsePage>

    fun musicGenres(): Result<List<MusicGenre>>

    fun searchHomeGenres(): Result<List<MusicGenre>> = musicGenres()

    fun musicGenreDetail(id: Long): Result<MusicGenreDetail>

    /** 可以一次返回完整内容，也可以逐模块更新；每次都是带稳定 key 的页面快照。 */
    fun genreContent(genre: MusicGenre): Flow<ContentPage> = flow {
        throw UnsupportedOperationException("后端未提供曲风页面内容")
    }

    fun contentBlock(key: String): Result<ContentBlock> =
        Result.failure(UnsupportedOperationException("后端未提供模块重试"))

    fun musicGenrePage(id: Long, content: MusicGenreContent = MusicGenreContent.SONGS, cursor: Long = 0, size: Int = 20, sort: Int = 0): Result<MusicGenrePage>

    fun qrKey(): Result<String>

    fun qrCreate(key: String): Result<String>

    fun qrCheck(key: String): Result<QrCheckStatus>

    fun setCookie(cookie: String): Boolean

    fun clearCookie(): Unit

    fun loginStatus(): Result<UserProfile?>

    fun songUrl(id: Long, level: String = "standard"): Result<SongAudio>

    fun songQuality(id: Long): Result<SongQualityInfo>

    fun songDetail(ids: List<Long>): Result<List<Song>>

    fun recommendSongs(afresh: Boolean = false): Result<List<Song>>

    fun historyDailyDates(): Result<List<String>>

    fun historyDailySongs(date: String): Result<List<Song>>

    fun reduceRecommendation(id: Long): Result<Unit>

    fun recommendResource(): Result<List<Playlist>>

    fun toplists(): Result<List<Ranking>>

    fun homeBlocks(): Result<List<HomeBlock>>

    fun discoveryPage(widthDp: Float, heightDp: Float, continuation: String): Result<DiscoveryPage>

    fun discoveryContent(widthDp: Float, heightDp: Float): Flow<ContentPage> = flow {
        throw UnsupportedOperationException("后端未提供发现页内容")
    }

    fun discoveryContentMore(continuation: String): Result<ContentPage> =
        Result.failure(UnsupportedOperationException("后端未提供发现页分页"))

    fun discoveryReleases(): Result<DiscoveryReleases>

    /** key 由入口提供；返回纯数据配置，公用展示页不解析后端业务名称。 */
    fun displayPage(key: String): Result<DisplayPage> =
        Result.failure(UnsupportedOperationException("后端未提供此展示页"))

    fun displayPageItems(key: String, listKey: String, cursor: String): Result<DisplayList> =
        Result.failure(UnsupportedOperationException("后端未提供列表分页"))

    fun memoryPlaylists(widthDp: Float, heightDp: Float, known: MemoryPlaylists?): Result<MemoryPlaylists>

    fun personalFm(): Result<List<Song>>

    fun radioOpening(userId: Long): Result<RadioOpening>

    fun radioNext(after: Long, played: Set<Long>): Result<List<Song>>

    fun weeklyTopSong(userId: Long): Result<Song>

    fun songSimi(songId: Long, count: Int = 3): Result<List<Song>>

    fun playlistTracks(playlistId: Long, limit: Int = 1000, offset: Int = 0): Result<List<Song>>

    fun recentSongs(): Result<List<RecentSong>>

    fun intelligenceSongs(id: Long, playlistId: Long, startId: Long): Result<List<Song>>

    fun likedPlaylistId(userId: Long): Result<Long>

    fun albumMetadata(albumId: Long): Result<AlbumMetadata>

    fun scrobble(songId: Long, sourceId: String, timeSeconds: Long): Result<Boolean>

    fun scrobbleStart(songId: Long, sourceId: String): Result<Boolean>

    fun playlistDetail(id: Long): Result<CollectionInfo>

    fun albumDetail(id: Long): Result<CollectionDetail>

    fun artistAlbums(id: Long): Result<List<CollectionInfo>>

    fun artistVideos(id: Long): Result<List<ArtistVideo>>

    fun mvUrl(id: Long): Result<String>
    fun mvMetadata(id: Long): Result<com.nevoit.cirro.data.model.MvMetadata>
    fun setMvSubscribed(id: Long, subscribed: Boolean): Result<Unit>

    fun artistCover(id: Long): Result<String>

    fun similarSongs(id: Long): Result<List<Song>>

    fun artistDetail(id: Long): Result<CollectionDetail>

    fun artistFollowDays(id: Long): Result<Long?>

    fun setCollectionSubscribed(kind: CollectionKind, id: Long, subscribe: Boolean): Result<Unit>

    fun likedSongIds(userId: Long): Result<Set<Long>>

    fun setSongLiked(id: Long, userId: Long, liked: Boolean): Result<Unit>

    fun ownedPlaylists(userId: Long): Result<List<Playlist>>

    fun addSongToPlaylist(songId: Long, playlistId: Long): Result<Unit>

    fun libraryCollections(kind: CollectionKind, userId: Long): Result<List<LibraryCollection>>

    fun likedTracks(playlistId: Long): Result<List<LibraryTrack>>

    fun listenTogether(userId: Long, request: String): String

    fun listenTogetherDeviceId(userId: Long): String

    fun listenTogetherSongModels(songs: List<org.json.JSONObject>): List<Song>

    fun listenTogetherProtocol(userId: Long, request: String): String

    fun listenTogetherSongs(userId: Long, ids: String): String

    fun listenTogetherRuntime(userId: Long, input: String): String
}
