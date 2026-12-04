package com.nevoit.cirro.backend.native

import com.nevoit.cirro.data.model.ContentBlock
import com.nevoit.cirro.data.model.ContentPage
import com.nevoit.cirro.data.model.ContentState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
internal data class NativeContentTask(val key: String, val loadingKeys: List<String>)

@Serializable
internal data class NativeContentPlan(val page: ContentPage, val requests: List<NativeContentTask>)

@Serializable
internal data class NativeContentUpdate(
    val blocks: List<ContentBlock>,
    val updateContinuation: Boolean = false,
    val continuation: String? = null,
)

internal fun nativeContentFlow(
    prepare: () -> Result<NativeContentPlan>,
    load: (String) -> Result<NativeContentUpdate>,
): Flow<ContentPage> = channelFlow {
    val plan = withContext(Dispatchers.IO) { prepare().getOrThrow() }
    var page = plan.page
    val mutex = Mutex()
    send(page)
    plan.requests.forEach { task ->
        launch {
            val result = withContext(Dispatchers.IO) { load(task.key) }.mapCatching { update ->
                require(update.blocks.all { it.key in task.loadingKeys }) { "模块请求返回了其他模块" }
                update
            }
            mutex.withLock {
                val update = result.getOrElse { error -> NativeContentUpdate(page.blocks
                    .filter { it.key in task.loadingKeys }
                    .map { it.copy(state = ContentState.Failed, error = error.message.orEmpty()) }) }
                val replacements = update.blocks.associateBy { it.key }
                page = page.copy(
                    blocks = page.blocks.map { replacements[it.key] ?: it },
                    continuation = if (update.updateContinuation) update.continuation else page.continuation,
                )
                send(page)
            }
        }
    }
}
