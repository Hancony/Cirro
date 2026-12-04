package com.nevoit.cirro.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenTogetherToastMessageTest {
    @Test
    fun concise_action_feedback_is_preserved() {
        assertEquals("退出同播共享未成功，请重试", listenTogetherToastMessage("退出同播共享未成功，请重试"))
        assertEquals("登录失效", listenTogetherToastMessage("  登录失效  "))
        assertEquals("同播共享已结束", listenTogetherToastMessage("一起听已结束"))
    }

    @Test
    fun details_that_cannot_fit_a_toast_are_not_presented() {
        assertNull(listenTogetherToastMessage("请求失败：" + "详细错误".repeat(20)))
        assertNull(listenTogetherToastMessage("请求失败\nIOException: timeout"))
        assertNull(listenTogetherToastMessage("请求失败\rIOException: timeout"))
        assertNull(listenTogetherToastMessage("  "))
    }
}
