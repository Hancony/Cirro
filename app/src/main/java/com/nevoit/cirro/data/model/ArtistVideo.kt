package com.nevoit.cirro.data.model

import kotlinx.serialization.Serializable

/**
 * 艺人页和搜索结果中的音乐视频。
 *
 * [width] / [height] 是**视频画面**的真实宽高（原生层取最高一档 mp4 的 `width`/`height`），
 * 卡片按它算缩略图比例；[cover] 的比例可能跟视频不一样（竖版视频的封面常被裁成 16:9），
 * 所以只当兜底用。[url] 保留兼容已有缓存；播放器按 MV ID 获取实时地址。
 */
@Serializable
data class ArtistVideo(
    val id: Long,
    val title: String = "",
    val cover: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val playCount: Long = 0L,
    val publishTimeMs: Long = 0L,
    val url: String = "",
    val artist: String = "",
)
