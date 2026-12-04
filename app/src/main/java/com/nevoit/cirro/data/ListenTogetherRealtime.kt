package com.nevoit.cirro.data

import com.nevoit.cirro.backend.CirroBackend

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONObject

sealed interface ListenTogetherRealtimeNotice {
    data class Message(val bizType: String, val serverExt: JSONObject) :
        ListenTogetherRealtimeNotice

    data class State(val phase: String) : ListenTogetherRealtimeNotice
    data class Error(
        val message: String,
        val code: Long? = null,
        val notifyUser: Boolean = true,
    ) : ListenTogetherRealtimeNotice
}

/** Subscription lifetime is local; native runtime shares and owns the account connection. */
class ListenTogetherRealtime internal constructor(
    private val backend: CirroBackend,
    val userId: Long,
    private val transport: (Long, String) -> String = backend.music::listenTogetherRuntime,
) {
    init { require(userId > 0) }
    fun events(sessionId: String, generation: Long): Flow<ListenTogetherRealtimeNotice> = flow {
        require(sessionId.isNotBlank() && generation >= 0)
        var handle = 0L
        suspend fun call(operation: String): JSONObject = withContext(Dispatchers.IO) {
            val envelope = JSONObject(transport(userId, JSONObject().put("operation", operation).put("handle", handle).toString()))
            if (!envelope.optBoolean("ok")) throw decodeRuntimeError(envelope)
            envelope.getJSONObject("body")
        }
        try {
            withContext(NonCancellable) { handle = call("subscribe").getLong("handle") }
            while (currentCoroutineContext().isActive) {
                val events = call("poll_realtime").getJSONArray("events")
                for (index in 0 until events.length()) {
                    val value = events.getJSONObject(index)
                    emit(when (value.getString("type")) {
                        "state" -> ListenTogetherRealtimeNotice.State(value.getString("phase"))
                        "message" -> ListenTogetherRealtimeNotice.Message(value.getString("biz_type"), value.getJSONObject("server_ext"))
                        "error" -> ListenTogetherRealtimeNotice.Error(value.getString("message"),
                            value.optLong("code").takeUnless { value.isNull("code") }, value.optBoolean("notify_user", true))
                        else -> error("未知同播共享通知")
                    })
                }
            }
        } finally { if (handle != 0L) withContext(NonCancellable) { call("unsubscribe") } }
    }
}

private val RealtimeUrlPattern = Regex("""\b(?:wss?|https?)://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
internal fun redactRealtimeUrls(message: String): String = RealtimeUrlPattern.replace(message, "[连接地址]")
