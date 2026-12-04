package com.nevoit.cirro.data

import com.nevoit.cirro.data.model.LibraryContent
import com.nevoit.cirro.data.model.AlbumMetadata
import com.nevoit.cirro.data.model.LibrarySnapshot
import com.nevoit.cirro.data.model.cachedSongs
import com.nevoit.cirro.data.model.libraryArtists
import com.nevoit.cirro.data.model.recentAlbums

// 由仓库的单个后台 collector 使用；排序器不在并发任务间共享。
internal class LibraryContentCache {
    private var source: LibrarySnapshot? = null
    private var content: LibraryContent? = null
    private var sorts: Map<LibrarySortPage, LibrarySort> = emptyMap()
    private var metadata: Map<Long, AlbumMetadata> = emptyMap()

    fun prepare(
        snapshot: LibrarySnapshot?,
        sorting: Map<LibrarySortPage, LibrarySort> = emptyMap(),
        albumMetadata: Map<Long, AlbumMetadata> = emptyMap(),
    ): LibraryContent? {
        if (snapshot == null) {
            source = null
            content = null
            metadata = emptyMap()
            return null
        }
        val before = source?.takeIf { it.userId == snapshot.userId }
        val previous = content?.takeIf { it.userId == snapshot.userId }
        val sameLikes = before?.likedSongs == snapshot.likedSongs
        val sameAlbums = before?.albums == snapshot.albums
        val sameAlbumMetadata = metadata === albumMetadata || (snapshot.likedSongs.all {
            metadata[it.albumId] == albumMetadata[it.albumId]
        } && snapshot.albums.all { metadata[it.info.id]?.explicit == albumMetadata[it.info.id]?.explicit })
        val songSort = sorting[LibrarySortPage.Songs] ?: LibrarySort()
        val albumSort = sorting[LibrarySortPage.Albums] ?: LibrarySort()
        val playlistSort = sorting[LibrarySortPage.Playlists] ?: LibrarySort()
        fun sameSort(page: LibrarySortPage, sort: LibrarySort) = (sorts[page] ?: LibrarySort()) == sort
        val albumIds = if (previous != null && sameAlbums) previous.albumIds
        else snapshot.albums.map { it.info.id }
        val prepared = LibraryContent(
            userId = snapshot.userId,
            playlists = if (previous != null && before?.playlists == snapshot.playlists &&
                sameSort(LibrarySortPage.Playlists, playlistSort)
            ) previous.playlists else snapshot.playlists.sortedForLibrary(playlistSort),
            artists = if (previous != null && sameLikes && sameAlbums &&
                before.artists == snapshot.artists &&
                before.artistCovers == snapshot.artistCovers
            ) previous.artists else snapshot.libraryArtists().sortedByLibraryName { it.info.title },
            albums = if (previous != null && sameLikes && sameAlbums && sameAlbumMetadata && before.likedTracks == snapshot.likedTracks &&
                sameSort(LibrarySortPage.Albums, albumSort)
            ) previous.albums else snapshot.recentAlbums(albumMetadata).sortedForLibrary(albumSort),
            songs = if (previous != null && sameLikes && previous.albumIds == albumIds &&
                before.albumSongs == snapshot.albumSongs && sameSort(LibrarySortPage.Songs, songSort) &&
                (songSort.field != LibrarySortField.AddedTime ||
                    (sameAlbums && before.likedTracks == snapshot.likedTracks))
            ) previous.songs else snapshot.cachedSongs().sortedForLibrary(songSort, snapshot),
            albumIds = albumIds,
        )
        source = snapshot
        content = prepared
        sorts = sorting
        metadata = albumMetadata
        return prepared
    }
}
