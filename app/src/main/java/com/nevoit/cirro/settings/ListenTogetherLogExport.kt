package com.nevoit.cirro.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.nevoit.cirro.data.ListenTogetherLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LogExportProvider : FileProvider()

internal suspend fun shareListenTogetherLog(context: Context, log: ListenTogetherLog) {
    val uri = withContext(Dispatchers.IO) {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val file = log.export("版本：${info.versionName} (${info.longVersionCode})；Android ${Build.VERSION.SDK_INT}")
        FileProvider.getUriForFile(context, "${context.packageName}.log-exports", file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, "同播共享日志", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "分享同播共享日志"))
}
