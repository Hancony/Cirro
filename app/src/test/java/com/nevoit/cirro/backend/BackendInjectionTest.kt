package com.nevoit.cirro.backend

import com.nevoit.cirro.data.AppleAlbumRepository
import com.nevoit.cirro.data.IntelligenceRepository
import com.nevoit.cirro.data.RadioRepository
import com.nevoit.cirro.data.SongLikeRepository
import com.nevoit.cirro.data.model.AppleAlbumMatch
import com.nevoit.cirro.data.model.CollectionInfo
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.Session
import com.nevoit.cirro.data.model.Song
import com.nevoit.cirro.data.model.UserProfile
import com.nevoit.cirro.di.appModule
import com.nevoit.cirro.lyrics.data.AppleAlbum
import com.nevoit.cirro.lyrics.data.AppleAlbumSearchResult
import com.nevoit.cirro.playback.ListeningEnd
import com.nevoit.cirro.playback.ListeningEvent
import com.nevoit.cirro.playback.ListeningSnapshot
import com.nevoit.cirro.playback.ListeningStream
import com.nevoit.cirro.playback.ListeningTrack
import com.nevoit.cirro.playback.PlaybackListeningSession
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class BackendInjectionTest {
    @Test
    fun productionDefinitionsUseTheSelectedBackendForRecommendationsAndRadio() = runBlocking {
        val expected = Song(42, "Alternative backend")
        val backend = TestBackend()
        backend.music = object : MusicBackend by unsupported() {
            override fun likedPlaylistId(userId: Long): Result<Long> {
                assertEquals(7L, userId)
                return Result.success(99)
            }

            override fun intelligenceSongs(id: Long, playlistId: Long, startId: Long): Result<List<Song>> {
                assertEquals(listOf(42L, 99L, 42L), listOf(id, playlistId, startId))
                return Result.success(listOf(expected))
            }

            override fun weeklyTopSong(userId: Long) = Result.success(expected)
        }
        val app = koinApplication {
            modules(appModule, module { single<CirroBackend> { backend } })
        }
        try {
            assertSame(backend, app.koin.get<CirroBackend>())
            val recommendations = app.koin.get<IntelligenceRepository>()
            val seed = recommendations.seed(42, null, 7).getOrThrow()
            assertEquals(listOf(expected), recommendations.songs(seed, 42).getOrThrow())
            assertEquals(expected, app.koin.get<RadioRepository>().seed(7).getOrThrow())
        } finally {
            app.close()
        }
    }

    @Test
    fun likesReadAndWriteThroughTheInjectedBackend() = runBlocking {
        val backend = TestBackend()
        val writes = mutableListOf<Triple<Long, Long, Boolean>>()
        backend.music = object : MusicBackend by unsupported() {
            override fun likedSongIds(userId: Long) = Result.success(setOf(42L))
            override fun setSongLiked(id: Long, userId: Long, liked: Boolean): Result<Unit> {
                writes += Triple(id, userId, liked)
                return Result.success(Unit)
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val session = MutableStateFlow<Session>(Session.LoggedIn(UserProfile(userId = 7)))
            val likes = SongLikeRepository(backend, scope, session)
            assertEquals(setOf(42L), likes.refreshNow(7).getOrThrow())
            likes.setLiked(42, 7, false).getOrThrow()
            assertEquals(listOf(Triple(42L, 7L, false)), writes)
            assertEquals(emptySet<Long>(), likes.snapshot.value.likedIds)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun albumResolutionUsesTheBackendMatchingPolicyAndCatalogTogether() = runBlocking {
        val backend = TestBackend()
        val album = AppleAlbum(id = "custom", videoUrl = "https://example.com/video")
        val info = CollectionInfo(CollectionKind.ALBUM, 123, title = "Album")
        val songs = listOf(Song(42))
        backend.lyrics = object : LyricsBackend by unsupported() {
            override fun appleAlbumSearch(term: String, storefront: String) =
                Result.success(AppleAlbumSearchResult(listOf(album), "cn"))

            override fun appleAlbumDetail(id: String, storefront: String) = Result.success(album)
        }
        backend.matching = object : CatalogMatchingBackend by unsupported() {
            override fun albumCandidates(info: CollectionInfo, albums: List<AppleAlbum>) = albums
            override fun matchAlbum(info: CollectionInfo, songs: List<Song>, albums: List<AppleAlbum>) = albums.single()
        }
        var saved = emptyMap<Long, AppleAlbumMatch>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val repository = AppleAlbumRepository(backend, scope, { saved }, { saved = it })
            val expected = AppleAlbumMatch("custom", "cn")
            assertEquals(expected, repository.resolve(info, songs))
            assertEquals(expected, saved[123L])
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun outputAccountingDeliversStartAndEndToTheSelectedReportingBackend() {
        val backend = TestBackend()
        val observations = mutableListOf<Pair<ListeningSnapshot, ListeningEnd?>>()
        backend.reporting = object : PlaybackReportingBackend by unsupported() {
            override fun event(snapshot: ListeningSnapshot, end: ListeningEnd?, errorCode: Int, eventTimeMs: Long): ListeningEvent {
                observations += snapshot to end
                return ListeningEvent("event-${observations.size}", snapshot.track.userId, JsonObject(emptyMap()))
            }
        }
        val events = mutableListOf<ListeningEvent>()
        val listening = PlaybackListeningSession(backend, { 1_000 }, events::add) {}
        val track = ListeningTrack(10, 42, 7, "list", "99", 180_000, "loop")
        listening.setTracks(listOf(track))
        listening.update(track.uid, 0)
        listening.output(ListeningStream(track.uid, 0), 2_000_000.0, 1_000_000.0, 2f)
        listening.finish(ListeningEnd.User)

        assertEquals(listOf(null, ListeningEnd.User), observations.map { it.second })
        assertEquals(2_000.0, observations.last().first.timeMs, 0.0)
        assertEquals(1_000L, observations.last().first.realTimeMs)
        assertEquals(listOf("event-1", "event-2"), events.map { it.id })
    }

    private class TestBackend : CirroBackend {
        override var music: MusicBackend = unsupported()
        override var lyrics: LyricsBackend = unsupported()
        override var matching: CatalogMatchingBackend = unsupported()
        override var reporting: PlaybackReportingBackend = unsupported()
        override fun initialize(storageDirectory: File) = Unit
        override fun restoreCredentials(credentials: String) = Unit
        override fun acceptCredentials(credentials: String) = Unit
        override fun clearCredentials() = Unit
    }

    companion object {
        private inline fun <reified T> unsupported(): T = Proxy.newProxyInstance(
            T::class.java.classLoader, arrayOf(T::class.java),
        ) { _, method, _ -> error("Unexpected backend operation: ${method.name}") } as T
    }
}
