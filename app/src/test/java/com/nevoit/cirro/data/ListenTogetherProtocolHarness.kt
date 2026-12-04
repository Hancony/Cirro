package com.nevoit.cirro.data

import java.io.Closeable
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/** Executes the same protocol::evaluate used by JNI; fixtures never load Android native libraries. */
internal class ListenTogetherProtocolHarness(private val ownerId: Long = 7) : Closeable {
    private val process = ProcessBuilder(resolveExecutable().toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    private val input = process.outputStream.bufferedWriter(StandardCharsets.UTF_8)
    private val output = process.inputStream.bufferedReader(StandardCharsets.UTF_8)
    private val reads = Executors.newSingleThreadExecutor { Thread(it, "duet-protocol-fixture").apply { isDaemon = true } }

    @Synchronized
    fun evaluate(operation: ListenTogetherAlgorithmOperation, params: JSONObject): Result<JSONObject> = runCatching {
        val request = JSONObject().put("owner_id", ownerId).put("request", JSONObject()
            .put("operation", operation.wire).put("params", params))
        input.write(request.toString())
        input.newLine()
        input.flush()
        val line = reads.submit<String> { output.readLine() ?: error("protocol harness exited before responding") }
            .get(10, TimeUnit.SECONDS)
        val envelope = JSONObject(line)
        if (!envelope.getBoolean("ok")) {
            throw ListenTogetherException(envelope.optLong("code"), envelope.optString("message"), envelope.optJSONObject("body"))
        }
        envelope.getJSONObject("body")
    }

    override fun close() {
        process.destroyForcibly()
        reads.shutdownNow()
        process.waitFor(2, TimeUnit.SECONDS)
        input.close()
        output.close()
    }

    companion object {
        private fun resolveExecutable(): Path {
            val configured = System.getProperty("cirro.listenTogetherProtocolExecutable")
                ?: System.getenv("CIRRO_LISTEN_TOGETHER_PROTOCOL_EXECUTABLE")
            if (configured != null) {
                val path = Path.of(configured).toAbsolutePath().normalize()
                check(Files.isRegularFile(path)) { "Protocol harness executable is missing: $path" }
                return path
            }
            val executable = if (System.getProperty("os.name").orEmpty().startsWith("Windows", true)) {
                "listen_together_protocol.exe"
            } else "listen_together_protocol"
            var directory: Path? = Path.of(System.getProperty("user.dir")).toAbsolutePath()
            while (directory != null) {
                val candidate = directory.resolve("API/ncm-api-rs/target/debug/examples/$executable")
                if (Files.isRegularFile(candidate)) return candidate
                directory = directory.parent
            }
            error("Build API/ncm-api-rs example listen_together_protocol or set cirro.listenTogetherProtocolExecutable before replay tests")
        }
    }
}
