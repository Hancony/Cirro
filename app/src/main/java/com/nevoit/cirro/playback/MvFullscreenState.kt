package com.nevoit.cirro.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue

internal class MvFullscreenState {
    var mediaId: Long? by mutableStateOf(null)
        private set
    var navigationRestore: MvNavigationInsets? by mutableStateOf(null, referentialEqualityPolicy())
        private set
    private var observedNavigation: MvNavigationInsets? = null
    internal var insetsTrace: ((String) -> Unit)? = null

    fun open(mediaId: Long) {
        if (mediaId > 0L) {
            insetsTrace?.invoke("========== 点击进入全屏 / ENTER_FULLSCREEN_CLICK ========== observed=$observedNavigation saved=$navigationRestore")
            if (navigationRestore == null) navigationRestore = observedNavigation
            this.mediaId = mediaId
            insetsTrace?.invoke("state.open active=true saved=$navigationRestore")
        }
    }

    fun close() {
        if (mediaId != null) insetsTrace?.invoke("========== 请求恢复竖屏 / EXIT_FULLSCREEN_REQUEST ========== saved=$navigationRestore")
        mediaId = null
    }

    fun observeNavigationInsets(insets: MvNavigationInsets) {
        insetsTrace?.invoke("baseline.observe candidate=$insets accepted=${mediaId == null && navigationRestore == null} previous=$observedNavigation saved=$navigationRestore")
        if (mediaId == null && navigationRestore == null) observedNavigation = insets
    }

    fun finishNavigationRestore(insets: MvNavigationInsets, actual: MvNavigationInsets = insets): Boolean {
        // During rotation the platform can report visible bars and matching root/Compose values
        // while every inset is still zero. Do not discard a nonzero baseline at that stage.
        val emptyAfterNonempty = insets.hasPadding && !actual.hasPadding
        val accepted = navigationRestore === insets && mediaId == null && !emptyAfterNonempty
        insetsTrace?.invoke("restore.finish requestedSaved=$insets actual=$actual accepted=$accepted emptyAfterNonempty=$emptyAfterNonempty currentSaved=$navigationRestore")
        if (accepted) {
            observedNavigation = actual
            navigationRestore = null
        }
        return accepted
    }

    fun updateVideo(mediaId: Long?) {
        if (this.mediaId != mediaId) close()
    }
}

internal data class MvNavigationInsets(
    val orientation: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val hasPadding: Boolean get() = left > 0 || top > 0 || right > 0 || bottom > 0
}
