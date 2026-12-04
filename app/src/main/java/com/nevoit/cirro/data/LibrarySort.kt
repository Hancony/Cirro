package com.nevoit.cirro.data

import android.icu.text.Transliterator
import android.os.Build
import androidx.annotation.RequiresApi
import com.nevoit.cirro.data.model.LibraryCollection
import com.nevoit.cirro.data.model.LibrarySnapshot
import com.nevoit.cirro.data.model.Song
import java.text.Collator
import java.util.Locale

enum class LibrarySortPage { Songs, Albums, Playlists }

enum class LibrarySortField { Name, Artist, Album, AddedTime }

data class LibrarySort(
    val field: LibrarySortField = LibrarySortField.AddedTime,
    val descending: Boolean = field == LibrarySortField.AddedTime,
)

internal fun <T> List<T>.sortedByLibraryName(
    descending: Boolean = false,
    name: (T) -> String,
): List<T> {
    if (size < 2) return this
    if (Build.VERSION.SDK_INT < 29) {
        val collator = Collator.getInstance(Locale.CHINA).apply { strength = Collator.PRIMARY }
        return sortedWith { first, second ->
            val comparison = collator.compare(name(first).trim(), name(second).trim())
            if (descending) -comparison else comparison
        }
    }
    return sortedByTransliteratedName(descending, name)
}

@RequiresApi(29)
private fun <T> List<T>.sortedByTransliteratedName(descending: Boolean, name: (T) -> String): List<T> {
    val transliterator = Transliterator.getInstance("Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC")
    val collator = Collator.getInstance(Locale.ENGLISH).apply { strength = Collator.PRIMARY }
    return map { item -> item to collator.getCollationKey(transliterator.transliterate(name(item).trim())) }
        .sortedWith { first, second ->
            if (descending) second.second.compareTo(first.second)
            else first.second.compareTo(second.second)
        }
        .map { it.first }
}

internal fun List<LibraryCollection>.sortedForLibrary(sort: LibrarySort): List<LibraryCollection> =
    when (sort.field) {
        LibrarySortField.AddedTime -> if (sort.descending) sortedByDescending { it.addedAtMs }
            else sortedBy { it.addedAtMs }
        LibrarySortField.Artist -> sortedByLibraryName(sort.descending) { it.info.author }
        else -> sortedByLibraryName(sort.descending) { it.info.title }
    }

internal fun List<Song>.sortedForLibrary(sort: LibrarySort, snapshot: LibrarySnapshot): List<Song> =
    when (sort.field) {
        LibrarySortField.Name -> sortedByLibraryName(sort.descending) { it.name }
        LibrarySortField.Artist -> sortedByLibraryName(sort.descending) { it.artistText }
        LibrarySortField.Album -> sortedByLibraryName(sort.descending) { it.album }
        LibrarySortField.AddedTime -> {
            // 歌曲可同时来自喜爱和多个已收藏专辑，取最近一次加入资料库的时间。
            val times = mutableMapOf<Long, Long>()
            fun add(id: Long, time: Long) {
                times[id] = times[id]?.let { maxOf(it, time) } ?: time
            }
            snapshot.likedTracks.forEach { add(it.id, it.addedAtMs) }
            snapshot.albums.forEach { album ->
                snapshot.albumSongs[album.info.id].orEmpty().forEach { add(it.id, album.addedAtMs) }
            }
            sortedWith { first, second ->
                val a = times[first.id]
                val b = times[second.id]
                when {
                    a == null -> if (b == null) 0 else 1
                    b == null -> -1
                    sort.descending -> b.compareTo(a)
                    else -> a.compareTo(b)
                }
            }
        }
    }
