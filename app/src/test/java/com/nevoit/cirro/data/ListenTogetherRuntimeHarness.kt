package com.nevoit.cirro.data

import com.nevoit.cirro.backend.native.NativeCirroBackend

import java.io.Closeable
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

/** Test IO surrounds the production Rust actor; no Kotlin session algorithm is retained. */
internal class ListenTogetherRuntimeHarness(
    parent: CoroutineScope,
    private val request: suspend (ListenTogetherOperation, JSONObject) -> Result<ListenTogetherResponse>,
    private val songs: suspend (List<Long>) -> Result<ListenTogetherResponse>,
    private val realtime: (String, Long) -> Flow<ListenTogetherRealtimeNotice>,
    private val nowMs: () -> Long,
) : Closeable {
    private val executable = resolveExecutable()
    private val process = ProcessBuilder(executable.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    private val input = process.outputStream.bufferedWriter(Charsets.UTF_8)
    private val output = process.inputStream.bufferedReader(Charsets.UTF_8)
    private val owner = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + owner)

    fun transport(userId: Long, raw: String): String {
        check(userId == 7L)
        val command = JSONObject(raw)
        val result = exchange(command)
        if (command.optString("operation") == "poll" && result.optBoolean("ok")) {
            val events = result.getJSONObject("body").getJSONArray("events")
            val platform = JSONArray()
            for (index in 0 until events.length()) {
                val event = events.getJSONObject(index)
                when (event.getString("type")) {
                    "network" -> scope.launch { answer(event) }
                    "realtime_start" -> scope.launch {
                        realtime("fixture", 1).collect { notice ->
                            val value = when (notice) {
                                is ListenTogetherRealtimeNotice.State -> JSONObject().put("type", "state").put("phase", notice.phase)
                                is ListenTogetherRealtimeNotice.Error -> JSONObject().put("type", "error").put("message", notice.message)
                                    .put("code", notice.code ?: JSONObject.NULL).put("notify_user", notice.notifyUser)
                                is ListenTogetherRealtimeNotice.Message -> JSONObject().put("type", "message")
                                    .put("biz_type", notice.bizType).put("server_ext", notice.serverExt)
                            }
                            withContext(Dispatchers.IO) { exchange(JSONObject().put("operation", "realtime_event").put("value", value)) }
                        }
                    }
                    else -> platform.put(event)
                }
            }
            result.getJSONObject("body").put("events", platform)
        }
        if (command.optString("operation") == "release") close()
        return result.toString()
    }

    private suspend fun answer(event: JSONObject) {
        val payload = event.getJSONObject("request")
        val params = payload.getJSONObject("params")
        val result = if (payload.getString("operation") == "song_details") {
            val ids = params.getJSONArray("ids")
            songs(List(ids.length()) { ids.getLong(it) })
        } else request(ListenTogetherOperation.entries.first { it.wire == payload.getString("operation") }, params)
        currentCoroutineContext().ensureActive()
        val response = JSONObject().put("operation", "network_reply").put("id", event.getLong("id"))
        result.fold(
            onSuccess = { response.put("ok", true).put("body", it.body) },
            onFailure = {
                response.put("ok", false).put("code", (it as? ListenTogetherException)?.code ?: 503)
                    .put("body", (it as? ListenTogetherException)?.body ?: JSONObject.NULL).put("message", it.message)
            },
        )
        withContext(Dispatchers.IO) { exchange(response) }
    }

    @Synchronized private fun exchange(command: JSONObject): JSONObject {
        command.put("now_ms", nowMs())
        input.write(command.toString()); input.newLine(); input.flush()
        return JSONObject(output.readLine() ?: error("runtime fixture exited"))
    }
    override fun close() { owner.cancel(); process.destroyForcibly() }

    companion object {
        private fun resolveExecutable(): Path {
            val name = if (System.getProperty("os.name").orEmpty().startsWith("Windows", true)) "listen_together_runtime.exe" else "listen_together_runtime"
            var directory: Path? = Path.of(System.getProperty("user.dir")).toAbsolutePath()
            while (directory != null) {
                val executable = directory.resolve("API/ncm-api-rs/target/debug/examples/$name")
                if (Files.isRegularFile(executable)) return executable
                directory = directory.parent
            }
            error("Build the listen_together_runtime Rust example before replay tests")
        }
    }
}

internal fun replaySession(
    userId: Long, host: ListenTogetherSessionHost, scope: CoroutineScope,
    request: suspend (ListenTogetherOperation, JSONObject) -> Result<ListenTogetherResponse>,
    songDetails: suspend (List<Long>) -> Result<ListenTogetherResponse>,
    realtime: (String, Long) -> Flow<ListenTogetherRealtimeNotice>,
    config: JSONObject = JSONObject(), lifecycleConfig: JSONObject = JSONObject(), privilegeConfig: JSONObject = JSONObject(),
    nowMs: () -> Long, onDiagnostic: (String) -> Unit = {},
): ListenTogetherSession {
    val harness = ListenTogetherRuntimeHarness(scope, request, songDetails, realtime, nowMs)
    return ListenTogetherSession(NativeCirroBackend, userId, host, scope, config, lifecycleConfig, privilegeConfig, nowMs, onDiagnostic, harness::transport)
}
