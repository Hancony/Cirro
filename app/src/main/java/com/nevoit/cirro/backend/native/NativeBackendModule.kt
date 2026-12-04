package com.nevoit.cirro.backend.native

import com.nevoit.cirro.backend.CirroBackend
import java.io.File
import org.koin.dsl.module

internal object NativeCirroBackend : CirroBackend {
    override val music = NativeMusicBackend
    override val lyrics = NativeLyricsBackend
    override val matching = NativeCatalogMatchingBackend
    override val reporting = NativePlaybackReportingBackend

    override fun initialize(storageDirectory: File) {
        // 开发者 token 缓存必须在 filesDir，且不能跟随可清理的歌词快照目录删除。
        lyrics.setAppleCacheDir(File(storageDirectory, "lyrics-engine").absolutePath)
    }

    override fun restoreCredentials(credentials: String) {
        music.setCookie(credentials)
        lyrics.setCookie(credentials)
    }

    override fun acceptCredentials(credentials: String) {
        // 扫码轮询已更新音乐库；再次 setCookie 会使已验证账号及一起听连接失效。
        lyrics.setCookie(credentials)
    }

    override fun clearCredentials() {
        music.clearCookie()
        lyrics.clearCookie()
    }
}

internal val nativeBackendModule = module {
    single<CirroBackend> { NativeCirroBackend }
}
