package com.nevoit.cirro.search

import com.nevoit.cirro.backend.native.NativeSearchConfiguration
import com.nevoit.cirro.backend.native.NativeMusicBackend
import com.nevoit.cirro.data.model.SearchCategoryOption
import com.nevoit.cirro.data.model.SearchConfiguration
import com.nevoit.cirro.data.model.SearchResultKind
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SearchConfigurationTest {
    private val custom = SearchConfiguration("Other provider", listOf(
        SearchCategoryOption(SearchResultKind.SONGS, "Tracks", "custom:tracks", "songs"),
        SearchCategoryOption(SearchResultKind.ARTISTS, "Musicians", "custom:artists", "artists"),
    ))

    @Test
    fun backendCanOmitBestResultsReorderRenameAndChooseItsOwnRequestIdentifiers() {
        val presentation = SearchPresentation(remoteConfiguration = custom)
        assertEquals(listOf("Tracks", "Musicians"), presentation.categories.map { it.title })
        assertEquals(SearchCategory.SONGS, presentation.category)
        presentation.useKeyword("query")
        presentation.category = SearchCategory.ARTISTS
        assertTrue(presentation.submit())
        assertEquals(SearchCategory.SONGS, presentation.category)
        assertEquals("Other provider", presentation.scopeTitle)
        assertEquals("custom:tracks", custom.option(SearchCategory.SONGS).queryType)
        assertEquals("custom:artists", custom.paginationTypes["artists"])
        assertEquals(SearchCategory.SONGS, custom.option(SearchCategory.BEST).kind)
    }

    @Test
    fun customCapabilitiesSurvivePresentationRestoreAndDoNotReplaceLocalLibrarySearch() {
        val presentation = SearchPresentation(remoteConfiguration = custom)
        presentation.useKeyword("query")
        presentation.submit()
        presentation.category = SearchCategory.ARTISTS
        val saver = SearchPresentation.saver(custom)
        val saved = with(saver) { androidx.compose.runtime.saveable.SaverScope { true }.save(presentation) }
        val restored = saver.restore(saved!!)!!
        assertEquals("query", restored.input.text)
        assertEquals(SearchCategory.ARTISTS, restored.category)
        assertEquals(custom.categories, restored.categories)
        restored.scope = SearchScope.LIBRARY
        assertEquals(SearchConfiguration.Library.categories, restored.categories)
        restored.submit()
        assertEquals(SearchCategory.BEST, restored.category)
    }

    @Test
    fun capabilitiesAreSerializableAndSingleCategoryProvidersAreValid() {
        assertEquals(custom, Json.decodeFromString<SearchConfiguration>(Json.encodeToString(custom)))
        val single = custom.copy(categories = custom.categories.take(1))
        assertEquals(1, SearchPresentation(remoteConfiguration = single).categories.size)
        assertEquals("1018", NativeSearchConfiguration.option(SearchCategory.BEST).queryType)
        assertEquals("1", NativeSearchConfiguration.paginationTypes["songs"])
        assertSame(NativeSearchConfiguration, NativeMusicBackend.searchConfiguration())
        assertTrue(runCatching { custom.copy(categories = listOf(custom.categories.first(), custom.categories.first())) }.isFailure)
        assertTrue(runCatching { custom.copy(defaultCategory = SearchCategory.BEST) }.isFailure)
    }
}
