package com.nevoit.cirro.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class ListenTogetherAlgorithmOperation(val wire: String) {
    SYNC_NEW("sync_new"),
    SYNC_TRANSITION("sync_transition"),
    TRANSPORT_NEW("transport_new"),
    TRANSPORT_TRANSITION("transport_transition"),
    LIFECYCLE_NEW("lifecycle_new"),
    LIFECYCLE_TRANSITION("lifecycle_transition"),
    PARSE_NOTIFICATION("parse_notification"),
    WEBSOCKET_HEADERS("websocket_headers"),
    PRIVILEGES_PLAN("privileges_plan"),
    PRIVILEGES_UPDATE("privileges_update"),
}

/** Legacy protocol harness vocabulary; production sessions use the native runtime directly. */
class ListenTogetherAlgorithms(
    val userId: Long,
    private val transport: (Long, String) -> String = NcmBridge::listenTogetherProtocol,
) {
    init {
        require(userId > 0)
    }

    suspend fun evaluate(
        operation: ListenTogetherAlgorithmOperation,
        params: JSONObject = JSONObject(),
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val request = JSONObject().put("operation", operation.wire).put("params", params)
            val envelope = JSONObject(transport(userId, request.toString()))
            if (!envelope.optBoolean("ok")) {
                throw ListenTogetherException(
                    code = if (envelope.isNull("code")) null else envelope.getLong("code"),
                    message = envelope.optString("message").ifBlank { "同播共享协议处理失败" },
                    body = envelope.optJSONObject("body"),
                )
            }
            envelope.getJSONObject("body")
        }
    }
}
