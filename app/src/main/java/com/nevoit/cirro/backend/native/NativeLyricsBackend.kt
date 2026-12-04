package com.nevoit.cirro.backend.native

import com.nevoit.cirro.lyrics.data.AmllTtml
import com.nevoit.cirro.lyrics.data.AppleAlbum
import com.nevoit.cirro.lyrics.data.AppleAlbumSearchResult
import com.nevoit.cirro.lyrics.data.AppleArtistHeader
import com.nevoit.cirro.lyrics.data.AppleCreditGroup
import com.nevoit.cirro.lyrics.data.AppleSearchResult
import com.nevoit.cirro.lyrics.data.AppleTtml
import com.nevoit.cirro.lyrics.data.NeteaseLyric
import com.nevoit.cirro.lyrics.data.QqLyric
import com.nevoit.cirro.lyrics.data.QqSongCandidate
import com.nevoit.cirro.backend.LyricsBackend
import com.nevoit.cirro.lyrics.data.LyricsBridge

// JNI 单例只在方法调用时访问，构造后端及解析依赖不能提前加载原生库。
internal object NativeLyricsBackend : LyricsBackend {
    override fun version(): String? =
        LyricsBridge.version()

    override fun setCookie(cookie: String): Boolean =
        LyricsBridge.setCookie(cookie)

    override fun clearCookie(): Unit =
        LyricsBridge.clearCookie()

    override fun setAppleToken(mediaUserToken: String): Boolean =
        LyricsBridge.setAppleToken(mediaUserToken)

    override fun setAppleCacheDir(dir: String): Unit =
        LyricsBridge.setAppleCacheDir(dir)

    override fun appleConfigured(): Boolean =
        LyricsBridge.appleConfigured()

    override fun qqSearch(term: String): Result<List<QqSongCandidate>> =
        LyricsBridge.qqSearch(term)

    override fun qqLyric(id: String): Result<QqLyric?> =
        LyricsBridge.qqLyric(id)

    override fun netease(id: Long): Result<NeteaseLyric?> =
        LyricsBridge.netease(id)

    override fun amll(ncmId: Long): Result<AmllTtml?> =
        LyricsBridge.amll(ncmId)

    override fun apple(amId: String): Result<AppleTtml> =
        LyricsBridge.apple(amId)

    override fun appleSearch(term: String, limit: Int, storefront: String): Result<AppleSearchResult> =
        LyricsBridge.appleSearch(term, limit, storefront)

    override fun appleArtistSearch(term: String, limit: Int, storefront: String): Result<AppleSearchResult> =
        LyricsBridge.appleArtistSearch(term, limit, storefront)

    override fun appleArtistHeader(id: String, storefront: String): Result<AppleArtistHeader> =
        LyricsBridge.appleArtistHeader(id, storefront)

    override fun appleSongCredits(id: String, storefront: String): Result<List<AppleCreditGroup>> =
        LyricsBridge.appleSongCredits(id, storefront)

    override fun appleArtistVideo(id: String, storefront: String): Result<String?> =
        LyricsBridge.appleArtistVideo(id, storefront)

    override fun appleAlbumSearch(term: String, storefront: String): Result<AppleAlbumSearchResult> =
        LyricsBridge.appleAlbumSearch(term, storefront)

    override fun appleAlbumDetail(id: String, storefront: String): Result<AppleAlbum> =
        LyricsBridge.appleAlbumDetail(id, storefront)

}
