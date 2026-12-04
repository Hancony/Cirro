package com.nevoit.cirro.backend.native

import com.nevoit.cirro.backend.PlaybackReportingBackend
import com.nevoit.cirro.data.NcmBridge
import com.nevoit.cirro.playback.ListeningSnapshot
import com.nevoit.cirro.playback.ListeningEnd
import com.nevoit.cirro.playback.ListeningEvent
import com.nevoit.cirro.playback.ReportBatch

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

internal object NativePlaybackReportingBackend : PlaybackReportingBackend {
    override fun event(snapshot: ListeningSnapshot, end: ListeningEnd?, errorCode: Int, eventTimeMs: Long): ListeningEvent =
        Json.decodeFromString(NcmBridge.playbackTransform(
            "listeningEvent", Json.encodeToString(EventRequest(snapshot, end, errorCode, eventTimeMs)),
        ).getOrThrow())

    override fun reports(
        event: ListeningEvent, context: JsonObject, processId: Int, networkStatus: String,
        timestamp: Long, nextSequence: Long, pendingIds: List<String>,
    ): ReportBatch = Json.decodeFromString(NcmBridge.playbackTransform(
        "reports", Json.encodeToString(ReportsRequest(event, context, processId, networkStatus, timestamp, nextSequence, pendingIds)),
    ).getOrThrow())

    override fun withContext(payload: JsonObject, context: JsonObject): JsonObject = Json.decodeFromString(
        NcmBridge.playbackTransform("reportContext", Json.encodeToString(ContextRequest(payload, context))).getOrThrow(),
    )

    override fun prepare(userId: Long, payload: String): Result<String> =
        NcmBridge.prepareScrobbleEvent(userId, payload)

    override fun send(userId: Long, payload: String): Result<Boolean> =
        NcmBridge.scrobbleEvent(userId, payload)

    @Serializable
    private data class EventRequest(val snapshot: ListeningSnapshot, val end: ListeningEnd?, val errorCode: Int, val eventTimeMs: Long)

    @Serializable
    private data class ReportsRequest(
        val event: ListeningEvent, val context: JsonObject, val processId: Int, val networkStatus: String,
        val timestamp: Long, val nextSequence: Long, val pendingIds: List<String>,
    )

    @Serializable
    private data class ContextRequest(val payload: JsonObject, val context: JsonObject)
}
