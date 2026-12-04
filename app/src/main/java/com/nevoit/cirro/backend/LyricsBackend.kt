package com.nevoit.cirro.backend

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

internal interface LyricsBackend {
    fun version(): String?

    fun setCookie(cookie: String): Boolean

    fun clearCookie(): Unit

    fun setAppleToken(mediaUserToken: String): Boolean

    fun setAppleCacheDir(dir: String): Unit

    fun appleConfigured(): Boolean

    fun qqSearch(term: String): Result<List<QqSongCandidate>>

    fun qqLyric(id: String): Result<QqLyric?>

    fun netease(id: Long): Result<NeteaseLyric?>

    fun amll(ncmId: Long): Result<AmllTtml?>

    fun apple(amId: String): Result<AppleTtml>

    fun appleSearch(term: String, limit: Int = 12, storefront: String = ""): Result<AppleSearchResult>

    fun appleArtistSearch(term: String, limit: Int = 12, storefront: String = ""): Result<AppleSearchResult>

    fun appleArtistHeader(id: String, storefront: String): Result<AppleArtistHeader>

    fun appleSongCredits(id: String, storefront: String): Result<List<AppleCreditGroup>>

    fun appleArtistVideo(id: String, storefront: String): Result<String?>

    fun appleAlbumSearch(term: String, storefront: String): Result<AppleAlbumSearchResult>

    fun appleAlbumDetail(id: String, storefront: String): Result<AppleAlbum>

}
