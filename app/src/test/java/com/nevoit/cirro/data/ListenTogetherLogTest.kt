package com.nevoit.cirro.data

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ListenTogetherLogTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun export_flushes_earlier_records_and_redacts_connection_urls_and_credentials() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val log = ListenTogetherLog(temporary.newFolder(), temporary.newFolder(), scope)
            log.debug("ListenTogetherSync", "first event")
            log.warn("ListenTogetherSync", "failed at wss://secret.invalid/socket?token=socket-secret")
            log.warn("ListenTogetherSync", "Authorization: Bearer authorization-secret")
            log.warn("ListenTogetherSync", "Cookie: MUSIC_U=cookie-secret; other=also-secret")
            log.warn("ListenTogetherSync", "{\"cookie\":\"json-cookie-secret\"}")
            log.warn("ListenTogetherSync", "{\"accessToken\":\"access-secret\",\"__csrf\":\"csrf-secret\"}")
            log.debug("ListenTogetherInvite", "last event")
            val file = withTimeout(5_000) { log.export("版本：测试") }
            assertEquals("txt", file.extension)
            val text = file.readText(Charsets.UTF_8)
            assertTrue(text.contains("Cirro 同播共享日志"))
            assertTrue(text.contains("版本：测试"))
            assertTrue(text.indexOf("D/ListenTogetherSync: first event") < text.indexOf("D/ListenTogetherInvite: last event"))
            assertTrue(text.contains("[连接地址]"))
            assertTrue(text.contains("[凭据已隐藏]"))
            assertFalse(text.contains("secret"))
        } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    @Test
    fun files_rotate_with_bounded_utf8_records_and_exports_remain_immutable() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val directory = temporary.newFolder()
        val exports = temporary.newFolder()
        try {
            val log = ListenTogetherLog(directory, exports, scope, maxFileBytes = 256)
            log.debug("Sync", "snapshot-original")
            val snapshot = log.export("")
            val saved = snapshot.readBytes()
            log.debug("Sync", "长记录🙂".repeat(200))
            assertFalse(log.export("").readText(Charsets.UTF_8).contains('\uFFFD'))
            repeat(12) { log.debug("Sync", "new-event-$it") }
            val latest = log.export("").readText(Charsets.UTF_8)
            assertTrue(latest.contains("new-event-11"))
            assertFalse(latest.contains("snapshot-original"))
            assertFalse(latest.contains('\uFFFD'))
            assertTrue(directory.listFiles()!!.all { it.length() <= 256 })
            assertTrue(directory.listFiles()!!.size <= 2)
            assertTrue(saved.contentEquals(snapshot.readBytes()))
            repeat(6) { log.export("") }
            assertEquals(5, exports.listFiles()!!.size)
        } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    @Test
    fun previous_process_records_survive_a_new_writer_and_empty_logs_still_export() = runBlocking {
        val directory = temporary.newFolder()
        val exports = temporary.newFolder()
        val firstScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val log = ListenTogetherLog(directory, exports, firstScope)
            assertTrue(log.export("").readText(Charsets.UTF_8).contains("暂无同播共享日志。"))
            log.debug("Sync", "before-process-restart")
            log.export("")
        } finally { firstScope.coroutineContext[Job]!!.cancelAndJoin() }
        val nextScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val next = ListenTogetherLog(directory, exports, nextScope)
            next.debug("Sync", "after-process-restart")
            val text = next.export("").readText(Charsets.UTF_8)
            assertTrue(text.contains("before-process-restart"))
            assertTrue(text.contains("after-process-restart"))
        } finally { nextScope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    @Test
    fun write_failures_do_not_crash_recording_and_failed_exports_do_not_stop_the_writer() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val blocked = temporary.newFile()
        val exports = File(temporary.root, "blocked-exports").apply { writeText("blocked", Charsets.UTF_8) }
        try {
            val log = ListenTogetherLog(blocked, exports, scope)
            log.warn("Sync", "cannot persist")
            val failure = runCatching { withTimeout(5_000) { log.export("") } }
            assertTrue(failure.isFailure)
            assertTrue(exports.delete())
            val text = log.export("").readText(Charsets.UTF_8)
            assertTrue(text.contains("写入失败的条目：1"))
        } finally { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }
}
