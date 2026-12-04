package com.nevoit.cirro.library

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.LibrarySort
import com.nevoit.cirro.data.LibrarySortField
import com.nevoit.cirro.data.LibrarySortPage
import com.nevoit.cirro.data.UiSettingsStore
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.component.PopupMenu
import com.nevoit.material.core.component.PopupMenuAnchor
import com.nevoit.material.core.component.PopupMenuEntry
import com.nevoit.material.theme.MaterialTheme
import org.koin.compose.koinInject

@Composable
internal fun BoxScope.LibrarySortButton(page: LibrarySortPage) {
    val settings = koinInject<UiSettingsStore>()
    val sorts by settings.librarySorts.collectAsStateWithLifecycle()
    val sort = sorts.getValue(page)
    val nameIcon = painterResource(
        if (sort.field != LibrarySortField.AddedTime && sort.descending) R.drawable.z_to_a
        else R.drawable.a_to_z
    )
    val artistIcon = painterResource(
        if (page == LibrarySortPage.Playlists) R.drawable.person else R.drawable.microphone_stand
    )
    val albumIcon = painterResource(R.drawable.album)
    val dateIcon = painterResource(R.drawable.calendar)
    val optionsIcon = painterResource(R.drawable.sliders_horizontal)
    val items = remember(page, sort, settings, nameIcon, artistIcon, albumIcon, dateIcon, optionsIcon) {
        librarySortMenuItems(
            page = page,
            sort = sort,
            icons = mapOf(
                LibrarySortField.Name to nameIcon,
                LibrarySortField.Artist to artistIcon,
                LibrarySortField.Album to albumIcon,
                LibrarySortField.AddedTime to dateIcon,
            ),
            optionsIcon = optionsIcon,
        ) { settings.setLibrarySort(page, it) }.map { entry ->
            if (entry is PopupMenuEntry.Item && entry.icon != null) {
                entry.copy(leadingContent = {
                    Icon(
                        painter = entry.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colors.primary,
                        modifier = Modifier.size(24.dp),
                    )
                })
            } else entry
        }
    }
    PopupMenu(
        items = items,
        anchor = PopupMenuAnchor.BottomEnd,
        modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
    ) { openMenu ->
        CircleIconButton(
            iconRes = R.drawable.ellipsis,
            label = "排序方式",
            background = MaterialTheme.colors.iconButtonBackground,
            tint = MaterialTheme.colors.onIconButton,
            onClick = openMenu,
        )
    }
}

internal fun librarySortMenuItems(
    page: LibrarySortPage,
    sort: LibrarySort,
    icons: Map<LibrarySortField, Painter> = emptyMap(),
    optionsIcon: Painter? = null,
    onSort: (LibrarySort) -> Unit,
): List<PopupMenuEntry> = buildList {
    val name = when (page) {
        LibrarySortPage.Songs -> "歌曲名称"
        LibrarySortPage.Albums -> "专辑名称"
        LibrarySortPage.Playlists -> "播放列表名称"
    }
    val fields = buildList {
        add(LibrarySortField.Name to name)
        add(LibrarySortField.Artist to if (page == LibrarySortPage.Playlists) "创建者" else "艺人")
        if (page == LibrarySortPage.Songs) add(LibrarySortField.Album to "专辑")
        add(LibrarySortField.AddedTime to "添加时间")
    }
    fields.forEach { (field, label) ->
        add(PopupMenuEntry.Item(text = label, icon = icons[field], selected = sort.field == field) {
            onSort(if (sort.field == field) sort else LibrarySort(field, descending = field == LibrarySortField.AddedTime))
        })
    }
    add(PopupMenuEntry.Divider())
    val orders = if (sort.field == LibrarySortField.AddedTime) {
        listOf(true to "最近添加在前", false to "最早添加在前")
    } else {
        listOf(false to "从 A 到 Z", true to "从 Z 到 A")
    }
    add(PopupMenuEntry.Item(
        text = "排序选项",
        icon = optionsIcon,
        submenu = orders.map { (descending, label) ->
            PopupMenuEntry.Item(text = label, selected = sort.descending == descending) {
                onSort(sort.copy(descending = descending))
            }
        },
    ))
}
