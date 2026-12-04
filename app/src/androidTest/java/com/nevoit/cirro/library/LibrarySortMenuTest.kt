package com.nevoit.cirro.library

import com.nevoit.cirro.data.LibrarySort
import com.nevoit.cirro.data.LibrarySortField
import com.nevoit.cirro.data.LibrarySortPage
import com.nevoit.material.core.component.PopupMenuEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySortMenuTest {
    @Test
    fun eachPageOffersRelevantFieldsAndAnOrderSubmenuAfterTheDivider() {
        val labels = mapOf(
            LibrarySortPage.Songs to listOf("歌曲名称", "艺人", "专辑", "添加时间"),
            LibrarySortPage.Albums to listOf("专辑名称", "艺人", "添加时间"),
            LibrarySortPage.Playlists to listOf("播放列表名称", "创建者", "添加时间"),
        )
        labels.forEach { (page, expected) ->
            val menu = librarySortMenuItems(page, LibrarySort()) {}
            assertEquals(expected, menu.take(expected.size).map { (it as PopupMenuEntry.Item).text })
            assertTrue(menu[expected.size] is PopupMenuEntry.Divider)
            val options = menu.last() as PopupMenuEntry.Item
            assertEquals("排序选项", options.text)
            assertEquals(listOf("从 A 到 Z", "从 Z 到 A"), options.submenu.map { (it as PopupMenuEntry.Item).text })
        }
    }

    @Test
    fun dateSortingDefaultsToNewestAndItsSubmenuChangesTheActualOrder() {
        var selected = LibrarySort()
        val menu = librarySortMenuItems(LibrarySortPage.Songs, selected) { selected = it }
        menu.filterIsInstance<PopupMenuEntry.Item>().single { it.text == "添加时间" }.onClick()
        assertEquals(LibrarySort(LibrarySortField.AddedTime, descending = true), selected)
        val dateMenu = librarySortMenuItems(LibrarySortPage.Songs, selected) { selected = it }
        val options = (dateMenu.last() as PopupMenuEntry.Item).submenu.filterIsInstance<PopupMenuEntry.Item>()
        assertEquals(listOf("最近添加在前", "最早添加在前"), options.map { it.text })
        assertTrue(options.first().selected)
        options.last().onClick()
        assertEquals(LibrarySort(LibrarySortField.AddedTime, descending = false), selected)
    }
}
