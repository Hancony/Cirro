package com.nevoit.material.core.component

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize

internal class BottomPopupMenuPage(
    val parent: BottomPopupMenuPage?,
    val onBack: () -> Unit,
    val content: @Composable BottomPopupMenuScope.() -> Unit,
) {
    val depth: Int = (parent?.depth ?: 0) + 1
    val progress = Animatable(0f)
    var exiting by mutableStateOf(false)
    var size by mutableStateOf(IntSize.Zero)
}

internal class BottomPopupMenuNavigation {
    var pages by mutableStateOf<List<BottomPopupMenuPage>>(emptyList())
        private set

    fun show(page: BottomPopupMenuPage) {
        if (isActive(page) || !isActive(page.parent)) return
        page.exiting = false
        pages = pages.filterNot { it === page } + page
    }

    fun hide(page: BottomPopupMenuPage) {
        pages.filter { it.belongsTo(page) }.forEach { child ->
            if (!child.exiting) {
                child.exiting = true
                child.onBack()
            }
        }
    }

    fun back(dismiss: () -> Unit) {
        val page = pages.lastOrNull { !it.exiting }
        if (page == null) dismiss() else hide(page)
    }

    fun finishDismiss(page: BottomPopupMenuPage) {
        if (page.exiting) remove(page)
    }

    fun remove(page: BottomPopupMenuPage) {
        pages = pages.filterNot { it.belongsTo(page) }
    }

    fun childrenOf(page: BottomPopupMenuPage?): List<BottomPopupMenuPage> =
        pages.filter { it.parent === page }

    // Exiting pages retain only their drawing; input follows the remaining navigation stack.
    fun isActive(page: BottomPopupMenuPage?): Boolean =
        pages.lastOrNull { !it.exiting } === page && page?.exiting != true

    private fun BottomPopupMenuPage.belongsTo(ancestor: BottomPopupMenuPage): Boolean {
        var current: BottomPopupMenuPage? = this
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent
        }
        return false
    }
}
