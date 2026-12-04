package com.nevoit.cirro.playback

import com.nevoit.cirro.backend.CirroBackend

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.util.AtomicFile
import android.util.Log
import com.nevoit.cirro.data.model.Session
import java.io.File
import java.io.FileNotFoundException
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** 待发事件先落盘再发送，存储和网络各自串行；服务退出不会取消应用级待发任务。 */
internal class PlaybackReportRepository(
    private val backend: CirroBackend,
    context: Context,
    private val scope: CoroutineScope,
    private val session: StateFlow<Session>,
    private val prepare: (Long, String) -> Result<String> = backend.reporting::prepare,
    private val send: (Long, String) -> Result<Boolean> = backend.reporting::send,
) {
    private val file = AtomicFile(File(context.filesDir, "playback/reports.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val messages = Channel<Message>(Channel.UNLIMITED)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val clientContext = buildJsonObject {
        put("sessionPrefix", "${System.currentTimeMillis()}#${Random.nextInt(100, 1000)}")
        put("httpAgent", System.getProperty("http.agent").orEmpty())
        put("osver", Build.VERSION.RELEASE)
    }

    init {
        scope.launch(Dispatchers.IO) {
            var saved = read()
            fun append(event: ListeningEvent, reportContext: JsonObject = clientContext) {
                val batch = backend.reporting.reports(
                    event, reportContext, Process.myPid(), networkStatus(), System.currentTimeMillis(),
                    saved.nextSequence, saved.pending.map { it.id },
                )
                saved = saved.copy(pending = saved.pending + batch.events, nextSequence = batch.nextSequence)
            }
            saved.active?.let { active ->
                append(active.event(backend, ListeningEnd.Interrupted, eventTimeMs = System.currentTimeMillis()),
                    saved.activeReportContext ?: clientContext)
                saved = saved.copy(active = null, activeReportContext = null)
            }
            var dirty = true
            var inFlight: String? = null
            val retries = mutableMapOf<Pair<Long, Boolean>, Retry>()
            for (message in messages) {
                when (message) {
                    is Message.Event -> {
                        val event = message.value
                        append(event)
                        if (event.payload["action"]?.jsonPrimitive?.content == "play" &&
                            event.id == "${saved.active?.sessionId}:end"
                        ) saved = saved.copy(active = null, activeReportContext = null)
                        dirty = true
                    }
                    is Message.Checkpoint -> {
                        saved = saved.copy(active = message.value,
                            activeReportContext = clientContext.takeIf { message.value != null })
                        dirty = true
                    }
                    is Message.Result -> {
                        inFlight = null
                        val key = saved.pending.firstOrNull { it.id == message.id }?.let(::retryKey)
                        if (message.accepted) {
                            saved = saved.copy(pending = saved.pending.filterNot { it.id == message.id })
                            dirty = true
                            retries.remove(key)
                            Log.d("CirroPlaybackReport", "播放事件已确认接收 id=${message.id}")
                        } else if (key != null) {
                            val failures = ((retries[key]?.failures ?: 0) + 1).coerceAtMost(8)
                            retries[key] = Retry(
                                failures,
                                android.os.SystemClock.elapsedRealtime() + minOf(300_000L, 1_000L shl failures),
                            )
                            Log.w("CirroPlaybackReport", "上报未确认接收，保留待发事件 id=${message.id} retry=$failures")
                        }
                    }
                    is Message.Prepared -> {
                        inFlight = null
                        val event = saved.pending.firstOrNull { it.id == message.id }
                        val payload = message.payload
                        if (event != null && payload != null) {
                            saved = saved.copy(pending = saved.pending.map {
                                if (it.id == event.id) it.copy(payload = payload) else it
                            })
                            dirty = true
                        } else if (event != null) {
                            val key = retryKey(event)
                            val failures = ((retries[key]?.failures ?: 0) + 1).coerceAtMost(8)
                            retries[key] = Retry(failures, android.os.SystemClock.elapsedRealtime() +
                                minOf(300_000L, 1_000L shl failures))
                            Log.w("CirroPlaybackReport", "播放日志文件准备失败，保留事件 id=${message.id}")
                        }
                    }
                    Message.Tick -> Unit
                }
                if (dirty) {
                    dirty = !runCatching { write(saved) }.isSuccess
                    if (dirty) Log.w("CirroPlaybackReport", "播放统计写盘失败，暂缓发送")
                }
                // 不能把旧账号待发记录用新账号的凭据发出去；未知或离线登录态只等待。
                val owner = (session.value as? Session.LoggedIn)?.profile?.userId?.takeIf { it > 0L }
                if (!dirty && inFlight == null) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    val next = saved.pending.firstOrNull {
                        it.userId == owner && now >= (retries[retryKey(it)]?.at ?: 0L)
                    }
                    if (next != null) {
                        inFlight = next.id
                        scope.launch(Dispatchers.IO) {
                            val currentOwner = (session.value as? Session.LoggedIn)?.profile?.userId
                            if (retryKey(next).second && next.payload["_upload"] == null) {
                                val payload = if (currentOwner == next.userId) runCatching {
                                    val payload = backend.reporting.withContext(next.payload, clientContext)
                                    json.parseToJsonElement(prepare(next.userId, payload.toString()).getOrThrow()).jsonObject
                                }.getOrNull() else null
                                messages.send(Message.Prepared(next.id, payload))
                            } else {
                                val accepted = currentOwner == next.userId &&
                                    runCatching { send(next.userId, next.payload.toString()).getOrThrow() }.getOrDefault(false)
                                messages.send(Message.Result(next.id, accepted))
                            }
                        }
                    }
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            while (true) {
                messages.send(Message.Tick)
                delay(1_000L)
            }
        }
    }

    fun enqueue(event: ListeningEvent) {
        messages.trySend(Message.Event(event))
    }

    fun checkpoint(snapshot: ListeningSnapshot?) {
        messages.trySend(Message.Checkpoint(snapshot))
    }

    @Suppress("DEPRECATION")
    private fun networkStatus(): String {
        // 保留官方日志的蜂窝制式语义；NetworkCapabilities 只区分蜂窝和 Wi-Fi。
        val network = connectivity?.activeNetworkInfo ?: return "null"
        if (!network.isAvailable || !network.isConnectedOrConnecting) return "null"
        if (network.type == ConnectivityManager.TYPE_WIFI) return "wifi"
        return when (network.subtype) {
            20 -> "5g"
            13 -> "4g"
            3, 5, 6, 8, 9, 10, 12, 14, 15 -> "3g"
            1, 2, 4, 7, 11 -> "2g"
            else -> if (network.subtypeName.uppercase() in setOf("TD-SCDMA", "WCDMA", "CDMA2000")) "3g" else "2g"
        }
    }

    private fun retryKey(event: ListeningEvent) =
        event.userId to (event.payload["action"]?.jsonPrimitive?.content?.startsWith("_") == true)

    private data class Retry(val failures: Int, val at: Long)

    private fun read(): Saved = try {
        val text = file.openRead().use { it.readBytes().toString(Charsets.UTF_8) }
        json.decodeFromString<Saved>(text).also { check(it.version == 1) }
    } catch (_: FileNotFoundException) {
        Saved()
    } catch (_: Exception) {
        Log.w("CirroPlaybackReport", "播放统计缓存无法读取")
        Saved()
    }

    private fun write(saved: Saved) {
        val directory = requireNotNull(file.baseFile.parentFile)
        check(directory.isDirectory || directory.mkdirs())
        val bytes = json.encodeToString(saved).toByteArray(Charsets.UTF_8)
        val output = file.startWrite()
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    @Serializable
    private data class Saved(
        val version: Int = 1,
        val nextSequence: Long = 0L,
        val pending: List<ListeningEvent> = emptyList(),
        val active: ListeningSnapshot? = null,
        val activeReportContext: JsonObject? = null,
    )

    private sealed interface Message {
        data class Event(val value: ListeningEvent) : Message
        data class Checkpoint(val value: ListeningSnapshot?) : Message
        data class Result(val id: String, val accepted: Boolean) : Message
        data class Prepared(val id: String, val payload: JsonObject?) : Message
        data object Tick : Message
    }
}
