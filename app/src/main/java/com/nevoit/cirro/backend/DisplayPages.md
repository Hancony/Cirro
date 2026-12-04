# 公用列表展示页

后端实现 `MusicBackend.displayPage(key)`，返回 `DisplayPage`。入口通过
`HomeCardAction.DisplayPage(key, title)` 引用页面，可用于大卡片或模块标题。
`key` 由后端定义，前端原样交回；不需要为每个页面新增 ViewModel 或路由类型。

`DisplayPage` 决定页标题、是否展示分段选择器、默认列表，以及各分段的数据。
`lists` 至少包含一个列表；空态用空的 `songs` 或 `collections` 表达。
每个列表的 `key` 必须非空且唯一，刷新和重排时保持身份稳定。

```kotlin
DisplayPage(
    title = "推荐歌曲",
    showSegmentedControl = true,
    initialListKey = "recommended",
    lists = listOf(
        DisplayList.Songs(
            key = "recommended",
            title = "为你推荐",
            songs = recommendedSongs,
            source = QueueSource(title = "为你推荐"),
            showPlayAll = true,
            showShuffle = true,
        ),
        DisplayList.Songs(
            key = "following",
            title = "关注艺人",
            songs = followedSongs,
            showPlayAll = false,
            showShuffle = false,
        ),
    ),
)
```

- `DisplayList.Songs`：歌曲长列表。两个播放按钮分别配置，均针对当前分段的歌曲；
  点击单曲也只将当前分段加入播放队列。`source` 提供队列署名和真实集合来源。
- `DisplayList.Collections`：封面网格，传入 `CollectionInfo` 列表；
  `showSubtitle` 决定是否显示封面下方的小标题。
- 关闭选择器时固定展示 `initialListKey` 对应的列表。开启时按照稳定 key 保存选择；
  刷新后若选中的 key 已移除，则回到后端指定的默认列表。

接口在后台线程调用。加载失败显示可重试错误，空列表显示空态，未确定登录身份时不发请求；
账号变化时重新取数。返回值均为可序列化数据，不传 Compose、回调或前端组件。

列表存在下一页时填写 `nextCursor`，由后端实现
`displayPageItems(pageKey, listKey, cursor)`。前端将游标原样传回，只合并对应分段，
保持已加载内容、按钮配置和其他分段不变。没有下一页时返回 `nextCursor = null`。
分页失败保留内容并显示重试；游标必须推进，避免自动加载陷入循环。
