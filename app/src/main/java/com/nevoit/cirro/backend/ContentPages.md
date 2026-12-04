# 页面内容与搜索能力

## 曲风页、发现页

`MusicBackend.genreContent(genre)` 和 `discoveryContent(widthDp, heightDp)` 返回
`Flow<ContentPage>`。简单后端可用 `flowOf(page)` 一次给完整内容；有独立请求时可先给
模块骨架，再逐模块更新。每次发出完整页面快照，`blocks` 顺序就是显示顺序。

`ContentPage`、`ContentBlock` 及其内容都可序列化，不包含 Compose 或回调。
模块使用非空且唯一的稳定 `key`；标题、布局数据和跳转目标都由后端提供。

支持的内容类型：

- `Text`：简介文本及折叠时的最大行数。
- `Songs`：按列给出的歌曲，前端不重新分组；`source` 提供播放来源。
- `Collections`：横滑封面列表及小标题开关。
- `Genres`：曲风卡片网格。
- `Banners`：轮播图片及点击目标。
- `Group`：组合模块，例如共用一个标题的歌曲区和封面区；子模块也使用稳定 key。

模块 `destination` 为可选的 `DisplayPageLink(key, title)`，打开公用展示页。
前端不解析 key；列表内容、选择器及分页见 [DisplayPages.md](DisplayPages.md)。

模块的 `state` 可以是 `Loading`、`Ready`、`Failed`。失败模块若有 `requestKey`，
前端调用 `contentBlock(requestKey)` 单独重试；返回的模块 key 必须保持不变。
不提供 requestKey 则重试整页。其他模块的内容不应因某个独立请求失败而被移除。

发现页有后续内容时返回 `continuation`，由 `discoveryContentMore(continuation)` 提供下一批模块。
游标是后端的 opaque token；前端按模块 key 合并，分页失败保留当前内容。

内置后端继续并发执行曲风页的五个请求、发现页的两个初始请求。展示协议只描述数据，
未新增网络请求；`Songs.resolveSongDetails` 延续原发现页点击播放时补充歌曲详情的行为，
不提前拉取所有推荐歌曲。

内置音源的页面计划、模块组装、排序、跳转 token 和搜索曲风筛选由
`API/ncm-android/src/presentation.rs`、`genres.rs` 实现。Kotlin 的 `NativeContentFlow`
只执行计划并合并结果；一个请求可以原子更新多个占位模块，避免发现页为了布局重复取数。

## 搜索能力

后端实现 `searchConfiguration()`，返回 `SearchConfiguration`：

- `providerTitle`：搜索来源名称。
- `categories`：支持的分类、显示名称、排列顺序及 `queryType`。
- `defaultCategory`：新提交搜索时选择的分类，不要求一定是“最佳结果”。
- `paginationTypes`：综合结果的分页字段到查询标识的映射，可包含未展示为分类的字段。

`SearchResultKind` 表示前端已有的渲染能力：最佳结果、艺人、专辑、歌曲、播放列表和音乐视频。
后端可以省略分类、改名、重排，或只提供一个分类。`queryType` 不限于网易的数字类型；
前端将配置中的值原样传给 `searchResults`。空的 queryType 表示后端的默认查询。

此方法是静态能力声明，会在构建搜索界面时读取，必须只返回内存中的配置，不能访问网络、
磁盘或初始化原生运行时。本地资料库搜索由客户端维护，不随在线后端的分类能力缩减。

内置配置的唯一来源是 `API/ncm-android/resources/source_configuration.json`。
构建时将它嵌入 `BuildConfig`，运行时只解码一次；不会为了读取分类启动 JNI。
