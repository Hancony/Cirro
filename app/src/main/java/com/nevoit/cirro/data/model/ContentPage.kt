package com.nevoit.cirro.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ContentPage(val title: String, val blocks: List<ContentBlock>, val continuation: String? = null) {
    init {
        require(blocks.all { it.key.isNotBlank() } && blocks.map { it.key }.distinct().size == blocks.size) {
            "页面模块 key 必须非空且唯一"
        }
    }
}

@Serializable
data class DisplayPageLink(val key: String, val title: String)

@Serializable
enum class ContentState { Loading, Ready, Failed }

@Serializable
data class ContentBlock(
    val key: String,
    val content: PageBlockContent,
    val title: String = "",
    val destination: DisplayPageLink? = null,
    val requestKey: String? = null,
    val state: ContentState = ContentState.Ready,
    val error: String = "",
)

@Serializable
sealed interface PageBlockContent {
    @Serializable
    @SerialName("text")
    data class Text(val text: String, val maxLines: Int = 3) : PageBlockContent {
        init { require(maxLines > 0) { "简介最大行数必须为正数" } }
    }

    @Serializable
    @SerialName("songs")
    data class Songs(
        val columns: List<List<Song>>,
        val source: QueueSource,
        val resolveSongDetails: Boolean = false,
    ) : PageBlockContent

    @Serializable
    @SerialName("collections")
    data class Collections(
        val items: List<CollectionInfo>,
        val showSubtitle: Boolean = true,
    ) : PageBlockContent

    @Serializable
    @SerialName("genres")
    data class Genres(val items: List<MusicGenre>) : PageBlockContent

    @Serializable
    @SerialName("group")
    data class Group(val blocks: List<ContentBlock>, val spacingDp: Int = 0) : PageBlockContent {
        init { require(blocks.all { it.key.isNotBlank() } && blocks.map { it.key }.distinct().size == blocks.size) {
            "组合内的模块 key 必须非空且唯一"
        } }
    }

    @Serializable
    @SerialName("banners")
    data class Banners(val items: List<DiscoveryBanner>) : PageBlockContent
}

fun ContentPage.withBlockOverrides(overrides: Map<String, ContentBlock>): ContentPage {
    if (overrides.isEmpty()) return this
    fun replace(block: ContentBlock): ContentBlock {
        // 子模块的 key 只在组合内唯一，单块重试必须按后端 requestKey 区分。
        val updated = block.requestKey?.let(overrides::get) ?: block
        val group = updated.content as? PageBlockContent.Group ?: return updated
        val children = group.blocks.map(::replace)
        return if (children.indices.any { children[it] !== group.blocks[it] }) {
            updated.copy(content = group.copy(blocks = children))
        } else updated
    }
    val updated = blocks.map(::replace)
    return if (updated.indices.any { updated[it] !== blocks[it] }) copy(blocks = updated) else this
}

fun ContentPage.appendPage(next: ContentPage): ContentPage = copy(
    blocks = (blocks + next.blocks).distinctBy { it.key },
    continuation = next.continuation,
)
