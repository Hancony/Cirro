package com.nevoit.cirro.lyrics.data

import kotlinx.serialization.Serializable

/** 网易歌词：三份独立文本，翻译/罗马音按行时间戳并入是在解析器里做的。 */
data class NeteaseLyric(
    val lrc: String,
    val translation: String,
    val roman: String,
) {
    /** 主歌词都没有 —— 这一级等于没取到。 */
    val isEmpty: Boolean get() = lrc.isBlank()
}

@Serializable
data class QqSongCandidate(
    val id: String = "",
    val name: String = "",
    val artists: List<String> = emptyList(),
    val album: String = "",
    val durationMs: Long = 0,
)

data class QqLyric(val qrc: String, val translation: String, val roman: String)

/**
 * AMLL TTML DB 的一首。
 *
 * [appleMusicIds] 来自 TTML 头部的 `amll:meta`，是「要不要再去 Apple 官方取一次」的依据。
 * 实测约 70% 条目带它；没有就是那首歌没有 Apple 对应版本，不是错误。
 */
data class AmllTtml(
    val ttml: String,
    val base: String,
    val appleMusicIds: List<String>,
)

/**
 * Apple TTML。[ttml] 为空说明没拿到，[reason] 说明为什么（目前只会是 `no_lyrics`）。
 *
 * [via] 是这份词的来源：`official`（登录后直连 amp-api）。
 *
 * [storefront] 是这次实际用的商店区域、[storefrontProbed] 说明它是探测出来的还是回落值。
 * 这两个字段是排障用的：catalog **按区域分区**（同一首中文歌在 `cn` 区有逐字词、在 `us` 区
 * 是零歌词），而 `reason` 只会写 `no_lyrics` —— 没有它们就分不清"这首歌没有官方词"和
 * "区域取错了"。
 */
data class AppleTtml(
    val ttml: String,
    val reason: String,
    val via: String,
    val storefront: String,
    val storefrontProbed: Boolean,
)

/**
 * Apple 搜索结果里的一个候选曲目。
 *
 * [durationMs] 是匹配的主要依据（同一首歌的不同版本靠时长分得开）；
 * [hasLyrics] 是 Apple 标称的「有歌词」，⚠️ **不保证有逐字**（`syllable-lyrics`）——
 * 那要真取一次才知道，所以它只能当加权项，不能当「有词」的判据。
 *
 * 所有字段都有默认值：原生层对某些区域会省字段，缺了不该让整条链解码失败。
 */
@Serializable
data class AppleSongCandidate(
    val id: String = "",
    val name: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0,
    val hasLyrics: Boolean = false,
    val artists: List<AppleArtistCandidate> = emptyList(),
)

@Serializable
data class AppleCreditPerson(
    val name: String = "",
    val roles: List<String> = emptyList(),
    val avatarUrl: String = "",
)

@Serializable
data class AppleCreditGroup(val title: String = "", val people: List<AppleCreditPerson> = emptyList())

@Serializable
data class AppleArtistCandidate(
    val id: String,
    val name: String = "",
)

/**
 * 一次 Apple 搜索的结果。
 *
 * [storefront] / [storefrontProbed] 与 [AppleTtml] 那两个同义（排障用）：区域取错时
 * 搜索结果照样有，但拿它去取词是空手 —— 分开记才能看出是"搜错了"还是"取不到"。
 */
@Serializable
data class AppleSearchResult(
    val songs: List<AppleSongCandidate>,
    val storefront: String,
    val storefrontProbed: Boolean,
)
