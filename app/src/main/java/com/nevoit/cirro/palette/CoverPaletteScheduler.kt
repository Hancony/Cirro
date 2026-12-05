package com.nevoit.cirro.palette

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class CoverPaletteScheduler(
    private val scope: CoroutineScope,
    private val extract: suspend (String) -> CoverSeed?,
) {
    private class Request(val url: String, parent: Job?) {
        val result = CompletableDeferred<CoverSeed?>(parent)
        var waiters = 0
        var running = false
        var prefetched = false
    }

    private val cache = ConcurrentHashMap<String, CoverSeed>()
    private val lock = Any()
    private val requests = mutableMapOf<String, Request>()
    private val foreground = LinkedHashSet<Request>()
    private val prefetch = LinkedHashSet<Request>()
    private var running = 0
    private var runningPrefetch = 0

    fun cached(url: String): CoverSeed? = cache[url]

    suspend fun seed(url: String): CoverSeed? {
        if (url.isEmpty()) return null
        cached(url)?.let { return it }
        val request = synchronized(lock) {
            cached(url)?.let { return it }
            val pending = requestFor(url)
            pending.waiters++
            if (!pending.running) {
                prefetch.remove(pending)
                foreground.add(pending)
            }
            dispatch()
            pending
        }
        try {
            return request.result.await()
        } finally {
            synchronized(lock) {
                request.waiters--
                if (request.waiters == 0 && foreground.remove(request)) {
                    if (request.prefetched) enqueuePrefetch(request)
                    else discard(request)
                }
            }
        }
    }

    fun prefetch(url: String) {
        if (url.isEmpty() || cache.containsKey(url)) return
        synchronized(lock) {
            if (!scope.isActive || cache.containsKey(url)) return
            val request = requestFor(url)
            request.prefetched = true
            if (!request.running && request.waiters == 0) {
                enqueuePrefetch(request)
                dispatch()
            }
        }
    }

    private fun requestFor(url: String): Request =
        requests.getOrPut(url) { Request(url, scope.coroutineContext[Job]) }

    private fun enqueuePrefetch(request: Request) {
        prefetch.remove(request)
        prefetch.add(request)
        if (prefetch.size > MaxQueuedPrefetches) {
            val oldest = prefetch.first()
            prefetch.remove(oldest)
            discard(oldest)
        }
    }

    private fun discard(request: Request) {
        requests.remove(request.url)
        request.result.cancel()
    }

    private fun dispatch() {
        while (scope.isActive && running < MaxRunning) {
            val visible = foreground.firstOrNull()
            if (visible != null) {
                foreground.remove(visible)
                start(visible, background = false)
            } else {
                if (runningPrefetch > 0) break
                val warmup = prefetch.firstOrNull() ?: break
                prefetch.remove(warmup)
                start(warmup, background = true)
            }
        }
    }

    private fun start(request: Request, background: Boolean) {
        request.running = true
        running++
        if (background) runningPrefetch++

        var result: CoverSeed? = null
        scope.launch {
            result = extract(request.url)
        }.invokeOnCompletion { error ->
            synchronized(lock) {
                result?.let { cache[request.url] = it }
                requests.remove(request.url)
                running--
                if (background) runningPrefetch--
                if (error == null) request.result.complete(result)
                else request.result.completeExceptionally(error)
                dispatch()
            }
        }
    }

    private companion object {
        const val MaxRunning = 2
        const val MaxQueuedPrefetches = 32
    }
}
