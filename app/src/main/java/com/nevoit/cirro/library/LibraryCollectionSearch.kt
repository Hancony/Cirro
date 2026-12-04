package com.nevoit.cirro.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.nevoit.cirro.data.model.CollectionKind
import com.nevoit.cirro.data.model.LibraryCollection
import com.nevoit.cirro.data.model.albumDisplayTitle
import com.nevoit.cirro.detail.normalizeSearchText
import com.nevoit.cirro.detail.searchTerms
import com.nevoit.cirro.search.ListSearchCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class LibraryCollectionSearchIndex private constructor(
    val collections: List<LibraryCollection>,
    private val text: List<String>,
) {
    suspend fun find(query: String): List<LibraryCollection> {
        val terms = searchTerms(query)
        if (terms.isEmpty() && query.isNotBlank()) return emptyList()
        val context = currentCoroutineContext()
        return buildList {
            text.forEachIndexed { index, searchable ->
                if (index % 64 == 0) context.ensureActive()
                if (terms.all(searchable::contains)) add(collections[index])
            }
        }
    }

    companion object {
        suspend fun build(collections: List<LibraryCollection>): LibraryCollectionSearchIndex {
            val context = currentCoroutineContext()
            val text = collections.mapIndexed { index, collection ->
                if (index % 64 == 0) context.ensureActive()
                val info = collection.info
                val title = if (info.kind == CollectionKind.ALBUM) {
                    albumDisplayTitle(info.title, info.albumType)
                } else info.title
                normalizeSearchText(buildString {
                    append(title)
                    if (info.kind != CollectionKind.ARTIST) {
                        append('\u0000').append(info.author)
                        collection.artistNames.forEach { append('\u0000').append(it) }
                    }
                })
            }
            return LibraryCollectionSearchIndex(collections, text)
        }
    }
}

internal class LibraryCollectionSearchResult(
    val collections: List<LibraryCollection>,
    val query: String,
    val matches: List<LibraryCollection>,
)

@Composable
internal fun rememberLibraryCollectionSearchResults(
    collections: List<LibraryCollection>,
    query: String,
    cache: ListSearchCache<LibraryCollectionSearchIndex, LibraryCollectionSearchResult> =
        remember { ListSearchCache() },
): LibraryCollectionSearchResult? {
    // An unchanged category may arrive as an equal new list when another category refreshes.
    // Keep its identity aligned with the index while allowing stale async results to be rejected.
    val source = remember(cache, collections) {
        cache.index?.collections?.takeIf { it == collections } ?: collections
    }
    val index by produceState(cache.index, cache, source) {
        value = cache.index?.takeIf { it.collections === source }
            ?: withContext(Dispatchers.Default) { LibraryCollectionSearchIndex.build(source) }
                .also { cache.index = it }
    }
    val result by produceState(
        cache.result?.takeIf { it.collections === source && it.query == query },
        cache, source, index, query,
    ) {
        if (query.isBlank()) {
            cache.result = null
            value = null
            return@produceState
        }
        val current = index?.takeIf { it.collections === source } ?: return@produceState
        val cached = cache.result?.takeIf { it.collections === source && it.query == query }
        if (cached != null) {
            value = cached
            return@produceState
        }
        delay(60)
        value = withContext(Dispatchers.Default) {
            LibraryCollectionSearchResult(source, query, current.find(query))
        }.also { cache.result = it }
    }
    // Keep the displayed rows while refreshed metadata is indexed and filtered. An empty
    // intermediate grid loses its scroll anchor before the replacement results arrive.
    return result?.takeIf { query.isNotBlank() && source.isNotEmpty() }
}
