package com.nevoit.cirro.settings

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nevoit.cirro.data.ListenTogetherLog
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListenTogetherLogExportTest {
    @Test
    fun exported_txt_is_readable_through_the_provider_while_private_logs_are_outside_its_roots() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        val logs = File(context.cacheDir, "log-test-$id")
        val exports = File(context.cacheDir, "listen-together-exports/test-$id")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val log = ListenTogetherLog(logs, exports, scope)
            log.debug("Sync", "share-test")
            val file = log.export("测试导出")
            val authority = "${context.packageName}.log-exports"
            val uri = FileProvider.getUriForFile(context, authority, file)
            assertEquals("content", uri.scheme)
            assertEquals("text/plain", context.contentResolver.getType(uri))
            val text = context.contentResolver.openInputStream(uri)!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
            assertTrue(text.contains("share-test"))
            assertTrue(runCatching { FileProvider.getUriForFile(context, authority, File(logs, "current.log")) }.isFailure)
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
            logs.deleteRecursively()
            exports.deleteRecursively()
        }
    }
}
