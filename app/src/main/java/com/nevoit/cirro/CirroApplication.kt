package com.nevoit.cirro

import com.nevoit.cirro.backend.CirroBackend
import com.nevoit.cirro.backend.native.nativeBackendModule

import android.app.Application
import com.nevoit.cirro.data.AccountRepository
import com.nevoit.cirro.data.LibraryRepository
import com.nevoit.cirro.data.SongLikeRepository
import com.nevoit.cirro.data.installImageLoader
import com.nevoit.cirro.di.appModule
import com.nevoit.cirro.lyrics.data.AppleMusicAccountRepository
import com.nevoit.cirro.playback.PlaybackConnection
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class CirroApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // 必须在任何一处取图之前装：给全站的网易云封面默认补上 1024 的尺寸参数。
        installImageLoader()

        val koin = startKoin {
            androidContext(this@CirroApplication)
            modules(nativeBackendModule, appModule)
        }.koin

        koin.get<CirroBackend>().initialize(filesDir)

        // 冷启动把磁盘上的登录态恢复到原生层。放这里而不是 MainActivity：
        // 恢复要在任何界面看到登录态之前就开始。
        koin.get<SongLikeRepository>()
        koin.get<LibraryRepository>()
        koin.get<AccountRepository>().restore()
        koin.get<PlaybackConnection>()

        // Apple Music 那份凭据也要回灌给歌词引擎（另一个 .so，自己持一份）。
        // 它没按时推，取词链第 1 级会一直以为自己没配 token。
        koin.get<AppleMusicAccountRepository>().restore()
    }
}
