package com.nevoit.material.core.component

import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class BottomSheetPredictiveBackDispatcherTest {
    @Test
    fun nestedNavigationReceivesCompletionWhileCancellationLeavesTheUnderlayUntouched() {
        val parent = NavigationEventDispatcher()
        val input = DirectNavigationEventInput().also(parent::addInput)
        val sheet = BottomSheetBackDispatcher()
        sheet.attach(parent)
        sheet.isEnabled = true
        val phases = mutableListOf<String>()
        val received = mutableListOf<NavigationEvent>()
        val handler = object : NavigationEventHandler<NavigationEventInfo>(
            initialInfo = NavigationEventInfo.None,
            isBackEnabled = true,
        ) {
            override fun onBackStarted(event: NavigationEvent) {
                phases += "start"
                received += event
            }

            override fun onBackProgressed(event: NavigationEvent) {
                phases += "progress"
                received += event
            }

            override fun onBackCancelled() { phases += "cancel" }
            override fun onBackCompleted() { phases += "complete" }
        }
        sheet.navigationEventDispatcher.addHandler(handler)
        parent.addHandler(object : NavigationEventHandler<NavigationEventInfo>(
            initialInfo = NavigationEventInfo.None,
            isBackEnabled = true,
        ) {
            override fun onBackCompleted() { phases += "underlay" }
        })

        try {
            val start = NavigationEvent(touchX = 2f, touchY = 300f, frameTimeMillis = 1000)
            val move = NavigationEvent(touchX = 160f, touchY = 420f, frameTimeMillis = 1048)
            input.backStarted(start)
            input.backProgressed(move)
            input.backCancelled()
            input.backStarted(start)
            input.backProgressed(move)
            input.backCompleted()

            assertEquals(listOf("complete"), phases)
            assertEquals(0, received.size)
        } finally {
            sheet.dispose()
            parent.dispose()
        }
    }
}
