package com.nevoit.cirro.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

internal class ListenTogetherLog(
    private val directory: File,
    private val exportDirectory: File,
    scope: CoroutineScope,
    private val maxFileBytes: Long = 512 * 1024,
    private val mirror: (level: String, tag: String, message: String) -> Unit = { _, _, _ -> },
) {
    private sealed interface Entry {
        data class Line(val text: String) : Entry
        data class Export(val header: String, val result: CompletableDeferred<Result<File>>) : Entry
    }

    private val entries = Channel<Entry>(512)
    private val dropped = AtomicInteger()
    private var writeFailures = 0
    private val timestamp = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS xxx").withZone(ZoneId.systemDefault())
    private val current get() = File(directory, "current.log")
    private val previous get() = File(directory, "previous.log")

    init {
        require(maxFileBytes >= 128)
        val writer = scope.launch(Dispatchers.IO) {
            for (entry in entries) when (entry) {
                is Entry.Line -> try { append(entry.text) }
                catch (_: Exception) { writeFailures++ }
                is Entry.Export -> entry.result.complete(runCatching { snapshot(entry.header) })
            }
        }
        writer.invokeOnCompletion {
            entries.close()
            while (true) {
                val entry = entries.tryReceive().getOrNull() ?: break
                if (entry is Entry.Export) entry.result.complete(Result.failure(IllegalStateException("日志记录已停止")))
            }
        }
    }

    fun debug(tag: String, message: String) = record("D", tag, message)

    fun warn(tag: String, message: String) = record("W", tag, message)

    private fun record(level: String, tag: String, message: String) {
        val safe = sanitizeListenTogetherLog(message).take(8 * 1024)
        val line = "${timestamp.format(Instant.now())} $level/$tag: $safe\n"
        if (entries.trySend(Entry.Line(line)).isFailure) dropped.incrementAndGet()
        mirror(level, tag, safe)
    }

    suspend fun export(header: String): File {
        val result = CompletableDeferred<Result<File>>()
        // The export shares the writer's queue, so all earlier accepted records are on disk first.
        entries.send(Entry.Export(header, result))
        return result.await().getOrThrow()
    }

    private fun append(line: String) {
        check(directory.isDirectory || directory.mkdirs()) { "无法创建日志目录" }
        val bytes = line.toByteArray(Charsets.UTF_8)
        val limit = minOf(maxFileBytes, 8 * 1024).toInt()
        val record = if (bytes.size <= limit) bytes else {
            var end = limit - 1
            while (end > 0 && bytes[end].toInt() and 0xc0 == 0x80) end--
            bytes.copyOf(end) + byteArrayOf(10)
        }
        if (current.exists() && current.length() + record.size > maxFileBytes) {
            Files.move(current.toPath(), previous.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        current.appendBytes(record)
    }

    private fun snapshot(header: String): File {
        check(exportDirectory.isDirectory || exportDirectory.mkdirs()) { "无法创建导出目录" }
        val output = File.createTempFile("cirro-shareplay-", ".txt", exportDirectory)
        try {
            output.outputStream().buffered().use { stream ->
                val title = buildString {
                    appendLine("Cirro 同播共享日志")
                    appendLine("导出时间：${timestamp.format(Instant.now())}")
                    appendLine(sanitizeListenTogetherLog(header))
                    if (dropped.get() > 0) appendLine("繁忙时未记录的条目：${dropped.get()}")
                    if (writeFailures > 0) appendLine("写入失败的条目：$writeFailures")
                    appendLine()
                }
                stream.write(title.toByteArray(Charsets.UTF_8))
                val logs = listOf(previous, current).filter { it.isFile }
                if (logs.isEmpty()) stream.write("暂无同播共享日志。\n".toByteArray(Charsets.UTF_8))
                for (file in logs) file.inputStream().use { it.copyTo(stream) }
            }
            exportDirectory.listFiles()?.filter { it != output && it.name.startsWith("cirro-shareplay-") && it.extension == "txt" }
                ?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
            return output
        } catch (error: Exception) {
            output.delete()
            throw error
        }
    }
}

private val LogHeaderCredential = Regex("(?im)[\"']?\\b(?:authorization|cookie|set-cookie)[\"']?\\s*[:=][^\\r\\n]*")
private val LogCredential = Regex("(?i)([\"']?(?:token|access_?token|refresh_?token|csrf|csrf_token|__csrf|music_u|music_a|password|secretKey|wsToken)[\"']?\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;}\\]]+)")

internal fun sanitizeListenTogetherLog(message: String): String = LogCredential.replace(
    LogHeaderCredential.replace(redactRealtimeUrls(message), "[凭据已隐藏]"),
) { "${it.groupValues[1]}[已隐藏]" }.replace('\r', ' ').replace('\n', ' ')
