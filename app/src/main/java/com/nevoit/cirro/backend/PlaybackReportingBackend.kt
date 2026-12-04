package com.nevoit.cirro.backend

import com.nevoit.cirro.playback.ListeningEnd
import com.nevoit.cirro.playback.ListeningEvent
import com.nevoit.cirro.playback.ListeningSnapshot
import com.nevoit.cirro.playback.ReportBatch
import kotlinx.serialization.json.JsonObject

internal interface PlaybackReportingBackend {
    fun event(snapshot: ListeningSnapshot, end: ListeningEnd?, errorCode: Int, eventTimeMs: Long): ListeningEvent
    fun reports(
        event: ListeningEvent,
        context: JsonObject,
        processId: Int,
        networkStatus: String,
        timestamp: Long,
        nextSequence: Long,
        pendingIds: List<String>,
    ): ReportBatch
    fun withContext(payload: JsonObject, context: JsonObject): JsonObject
    fun prepare(userId: Long, payload: String): Result<String>
    fun send(userId: Long, payload: String): Result<Boolean>
}
