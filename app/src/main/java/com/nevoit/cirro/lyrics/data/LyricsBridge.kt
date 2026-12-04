package com.nevoit.cirro.lyrics.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/**
 * 歌词取词引擎（`libcirro_lyrics.so`）的桥。
 *
 * ⚠️ 这是**独立于 [com.nevoit.cirro.data.NcmBridge] 的第二个原生库**，网易 cookie 各持一份 ——
 * 推 cookie 时两边必须一起推（见 `AccountRepository`），否则会出现「界面显示已登录、
 * 歌词却按未登录取」的怪状态。
 *
 * 与桥的约定跟 `NcmBridge` 完全一致：原生层一律返回 JSON，成败都走正常返回，
 * 这里翻译成 [Result]；`Result.success(null)` 表示「这一级没有词」（正常），
 * 只有 [Result.failure] 才是请求本身出了问题。
 */
internal object LyricsBridge {

    private val json = Json { ignoreUnknownKeys = true }

    init {
        System.loadLibrary("cirro_lyrics")
    }

    /** 原生库版本号，自检用。 */
    fun version(): String? =
        decode(nativeVersion()).getOrNull()?.version?.ifEmpty { null }

    /** 设置网易 cookie（与 `NcmBridge.setCookie` 同进同退）。 */
    fun setCookie(cookie: String): Boolean = nativeSetCookie(cookie) == 0

    /** 清空网易登录态。 */
    fun clearCookie() {
        nativeClearCookie()
    }

    /**
     * 配置 Apple Music 凭据。
     *
     * [mediaUserToken] 是 Apple Music **订阅账号**的 `media-user-token`，与网易 cookie 无关；
     * 传空串 = 未登录，跳过 Apple 歌词。
     *
     * 开发者 access token、storefront、language 全由原生层自己弄（抓 Apple 网页 /
     * 问 `/v1/me/storefront`），上层不用也不该管 —— 与原项目一致。
     */
    fun setAppleToken(mediaUserToken: String): Boolean =
        nativeSetAppleToken(mediaUserToken) == 0

    /**
     * 下发**开发者 token 的落盘缓存目录**（App 启动时调一次就够）。
     *
     * 原生层拿不到 Context，这个可写路径只能由上层给 —— 传 `context.filesDir` 下的一个子目录，
     * 别用 `cacheDir`（系统会清，那就白缓存了）。
     *
     * 开发者 token 与账号无关、抓一次能用几小时，缓存下来是为了**冷启动不重抓**那个
     * 一百多 KB 的网页 + JS。传空串 = 不落盘（只在进程内存里缓存）。
     */
    fun setAppleCacheDir(dir: String) {
        nativeSetAppleCacheDir(dir)
    }

    /** 是否已配置 Apple 凭据。 */
    fun appleConfigured(): Boolean =
        decode(nativeAppleConfigured()).getOrNull()?.configured ?: false

    fun qqSearch(term: String): Result<List<QqSongCandidate>> =
        decode(nativeQqSearch(term)).map { it.qqSongs }

    fun qqLyric(id: String): Result<QqLyric?> = decode(nativeQqLyric(id)).map {
        if (it.qrc.isBlank()) null else QqLyric(it.qrc, it.translation, it.roman)
    }

    /** 网易 LRC（只逐行）。空即这一级没取到。 */
    fun netease(id: Long): Result<NeteaseLyric?> = decode(nativeNetease(id.toString())).map { body ->
        if (body.empty) {
            null
        } else {
            NeteaseLyric(
                lrc = body.lrc,
                translation = body.translation,
                roman = body.roman,
            )
        }
    }

    /** AMLL TTML DB。返回 null 表示库里没有这首。 */
    fun amll(ncmId: Long): Result<AmllTtml?> = decode(nativeAmll(ncmId.toString())).map { body ->
        if (!body.found) {
            null
        } else {
            AmllTtml(
                ttml = body.ttml,
                base = body.base,
                appleMusicIds = body.appleMusicIds,
            )
        }
    }

    /**
     * Apple 官方歌词，需要 `media-user-token`。
     *
     * [AppleTtml.ttml] 为空表示没拿到（这首歌确实没有 / 请求失败）。
     */
    fun apple(amId: String): Result<AppleTtml> = decode(nativeApple(amId)).map { body ->
        AppleTtml(
            ttml = body.ttml,
            reason = body.reason,
            via = body.via,
            storefront = body.storefront,
            storefrontProbed = body.storefrontProbed,
        )
    }

    /**
     * 搜 Apple Music，拿候选曲目。
     *
     * 这是**不依赖 AMLL 的 Apple id 入口**。在此之前 Apple 取词只能靠 AMLL 的
     * `amll:meta` 给 id，而 AMLL 索引只覆盖网易曲库的一小部分 —— 没命中的歌永远
     * 「跳过(无 appleId)」，够不到官方逐字词。自己搜之后，入口覆盖率交给 Apple 曲库本身。
     *
     * 🔴 **不需要登录**：只靠原生层从 Apple 网页抓来的开发者 token 即可。
     *
     * [term] 一般是「歌名 歌手」。返回全部候选，目录匹配规则由原生层处理。
     *
     * [storefront] 空串 = 自动（已登录用账号区域、未登录用原生层默认区域）；非空 = 显式
     * 指定区域（未登录时 `cn` 搜不到够格候选、拿 `us` 兜一次用）。
     */
    fun appleSearch(
        term: String,
        limit: Int = 12,
        storefront: String = "",
    ): Result<AppleSearchResult> =
        decode(nativeAppleSearch(term, limit.toString(), storefront)).map { body ->
            AppleSearchResult(
                songs = body.songs,
                storefront = body.storefront,
                storefrontProbed = body.storefrontProbed,
            )
        }

    fun appleArtistSearch(
        term: String,
        limit: Int = 12,
        storefront: String = "",
    ): Result<AppleSearchResult> =
        decode(nativeAppleArtistSearch(term, limit.toString(), storefront)).map { body ->
            AppleSearchResult(body.songs, body.storefront, body.storefrontProbed)
        }

    fun appleArtistHeader(id: String, storefront: String): Result<AppleArtistHeader> =
        decode(nativeAppleArtistHeader(id, storefront)).map { it.header }

    fun appleSongCredits(id: String, storefront: String): Result<List<AppleCreditGroup>> =
        decode(nativeAppleSongCredits(id, storefront)).map { it.credits }

    fun appleArtistVideo(id: String, storefront: String): Result<String?> =
        appleArtistHeader(id, storefront).map { it.videoUrl }

    fun appleAlbumSearch(term: String, storefront: String): Result<AppleAlbumSearchResult> =
        decode(nativeAppleAlbumSearch(term, storefront)).map { AppleAlbumSearchResult(it.albums, it.storefront) }

    fun appleAlbumDetail(id: String, storefront: String): Result<AppleAlbum> =
        decode(nativeAppleAlbumDetail(id, storefront)).map { body ->
            body.album.copy(
                description = decodeAppleAlbumDescription(body.album.description),
                descriptionHtml = body.album.description,
            )
        }

    internal fun match(operation: String, payload: String): JsonElement =
        decode(nativeMatch(operation, payload)).getOrThrow().matchResult

    private external fun nativeMatch(operation: String, payload: String): String

    private fun decode(raw: String?): Result<BridgeResponse> = runCatching {
        val body = json.decodeFromString<BridgeResponse>(
            raw ?: throw IllegalStateException("原生层返回空")
        )
        if (!body.ok) throw IllegalStateException(body.message.ifEmpty { "未知错误" })
        body
    }

    private external fun nativeVersion(): String

    private external fun nativeSetCookie(cookie: String): Int

    private external fun nativeClearCookie()

    private external fun nativeSetAppleToken(mediaUserToken: String): Int

    private external fun nativeSetAppleCacheDir(dir: String)

    private external fun nativeAppleConfigured(): String

    private external fun nativeNetease(id: String): String

    private external fun nativeQqSearch(term: String): String

    private external fun nativeQqLyric(id: String): String

    private external fun nativeAmll(ncmId: String): String

    private external fun nativeApple(amId: String): String

    private external fun nativeAppleSearch(term: String, limit: String, storefront: String): String

    private external fun nativeAppleArtistSearch(term: String, limit: String, storefront: String): String

    private external fun nativeAppleArtistHeader(id: String, storefront: String): String

    private external fun nativeAppleSongCredits(id: String, storefront: String): String

    private external fun nativeAppleAlbumSearch(term: String, storefront: String): String

    private external fun nativeAppleAlbumDetail(id: String, storefront: String): String
}

/**
 * 原生层的统一信封。字段是四个接口的并集，缺的走默认值 —— 与 `NcmBridge.BridgeResponse`
 * 同一套写法，加接口不用改这里。
 */
@Serializable
private data class BridgeResponse(
    val ok: Boolean = false,
    val message: String = "",
    val matchResult: JsonElement = JsonNull,
    // 通用
    val version: String = "",
    val configured: Boolean = false,
    val qqSongs: List<QqSongCandidate> = emptyList(),
    val qrc: String = "",
    // 网易
    val empty: Boolean = false,
    val lrc: String = "",
    val translation: String = "",
    val roman: String = "",
    // AMLL
    val found: Boolean = false,
    val ttml: String = "",
    val base: String = "",
    val appleMusicIds: List<String> = emptyList(),
    // Apple
    val reason: String = "",
    val via: String = "",
    val storefront: String = "",
    val storefrontProbed: Boolean = false,
    // Apple 搜索
    val songs: List<AppleSongCandidate> = emptyList(),
    val credits: List<AppleCreditGroup> = emptyList(),
    val header: AppleArtistHeader = AppleArtistHeader(),
    val albums: List<AppleAlbum> = emptyList(),
    val album: AppleAlbum = AppleAlbum(),
)
