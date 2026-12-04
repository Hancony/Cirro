package com.nevoit.cirro.backend

import com.nevoit.cirro.backend.native.NativeContentUpdate
import com.nevoit.cirro.backend.native.nativeContentFlow
import com.nevoit.cirro.data.NcmBridge
import com.nevoit.cirro.data.model.*
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class BackendPageContentTest {
    @Test
    fun rustGenrePlanDecodesThroughJniAndKeepsFiveIndependentRequests() = runBlocking {
        val genre = MusicGenre(4_000_000_001, "Title : / 中文", children = listOf(MusicGenre(2, "Child")))
        val plan = NcmBridge.contentPlan(buildJsonObject {
            put("kind", "genre"); put("genre", Json.encodeToJsonElement(genre))
        }).getOrThrow()
        val calls = ConcurrentLinkedQueue<String>()
        val snapshots = nativeContentFlow({ Result.success(plan) }) { key ->
            calls += key
            val task = plan.requests.first { it.key == key }
            Result.success(NativeContentUpdate(plan.page.blocks.filter { it.key in task.loadingKeys }
                .map { it.copy(state = ContentState.Ready) }))
        }.toList()
        assertEquals(5, plan.requests.size)
        assertEquals(5, calls.size)
        assertEquals(6, snapshots.size)
        assertEquals(genre.name, snapshots.last().title)
        assertEquals(plan.page.blocks.map { it.key }, snapshots.last().blocks.map { it.key })
        assertTrue(snapshots.last().blocks.all { it.state == ContentState.Ready })
        assertEquals(genre.children, (snapshots.last().blocks.last().content as PageBlockContent.Genres).items)
        assertEquals(snapshots.last(), Json.decodeFromString<ContentPage>(Json.encodeToString(snapshots.last())))
    }

    @Test
    fun failedNativeTaskDoesNotDiscardOtherResultsOrResetContinuation() = runBlocking {
        val plan = NcmBridge.contentPlan(buildJsonObject {
            put("kind", "discovery"); put("widthDp", 400); put("heightDp", 800)
        }).getOrThrow()
        val feed = plan.requests.first { it.loadingKeys.size == 2 }
        val snapshots = nativeContentFlow({ Result.success(plan) }) { key ->
            if (key != feed.key) Result.failure(IllegalStateException("offline")) else Result.success(
                NativeContentUpdate(plan.page.blocks.filter { it.key in feed.loadingKeys }.map { it.copy(state = ContentState.Ready) },
                    updateContinuation = true, continuation = "opaque:cursor"),
            )
        }.toList()
        assertEquals(2, plan.requests.size)
        assertEquals(3, snapshots.size)
        assertEquals("opaque:cursor", snapshots.last().continuation)
        assertTrue(snapshots.last().blocks.filter { it.key in feed.loadingKeys }.all { it.state == ContentState.Ready })
        assertEquals(1, snapshots.last().blocks.count { it.state == ContentState.Failed })
        assertTrue(NcmBridge.displayPage("unknown").isFailure)
    }

    @Test
    fun retryingANestedModuleDoesNotResetOtherModulesOrDependOnItsLocalKey() {
        val first = ContentBlock("songs", PageBlockContent.Text("first"), requestKey = "provider:first")
        val second = ContentBlock("songs", PageBlockContent.Text("second"), requestKey = "provider:second")
        val firstGroup = ContentBlock("first", PageBlockContent.Group(listOf(first)))
        val secondGroup = ContentBlock("second", PageBlockContent.Group(listOf(second)))
        val page = ContentPage("Page", listOf(firstGroup, secondGroup))
        assertSame(page, page.withBlockOverrides(emptyMap()))
        val retried = first.copy(content = PageBlockContent.Text("loaded"))
        val updated = page.withBlockOverrides(mapOf("provider:first" to retried))
        assertSame(secondGroup, updated.blocks[1])
        assertSame(retried, (updated.blocks[0].content as PageBlockContent.Group).blocks.single())
        assertSame(updated, updated.withBlockOverrides(mapOf("provider:first" to retried)))
    }

    @Test
    fun lateInitialModuleUpdatesKeepAlreadyLoadedContinuationContentAndItsCursor() {
        val base = ContentBlock("base", PageBlockContent.Text("base"))
        val extra = ContentBlock("extra", PageBlockContent.Text("next page"))
        val initial = ContentPage("Title", listOf(base), "first-cursor")
        val continuation = ContentPage("Ignored title", listOf(extra), "second-cursor")
        val late = initial.copy(blocks = listOf(base, ContentBlock("late", PageBlockContent.Text("slow request"))))
        val combined = late.appendPage(continuation)
        assertEquals(listOf("base", "late", "extra"), combined.blocks.map { it.key })
        assertEquals("Title", combined.title)
        assertEquals("second-cursor", combined.continuation)
        assertSame(extra, combined.blocks.last())
    }
}
