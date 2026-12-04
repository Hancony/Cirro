package com.nevoit.material.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationBackStackTest {
    @Test
    fun completingAnOlderReturnCannotCloseANewerPage() {
        val navigator = Navigator("root")
        navigator.open("first")
        val returning = navigator.current
        navigator.open("second")
        val visible = navigator.current

        assertNull(navigator.closeTop(returning.id))
        assertEquals(visible, navigator.current)
        assertEquals(listOf("root", "first", "second"), navigator.backStack.map { it.destination })
    }

    @Test
    fun returningTwiceCannotPopTheUnderlyingPageOrRoot() {
        val navigator = Navigator("root")
        navigator.open("first")
        val first = navigator.current
        navigator.open("second")
        val second = navigator.current

        assertEquals(second, navigator.closeTop(second.id))
        assertNull(navigator.closeTop(second.id))
        assertEquals(first, navigator.current)
        assertEquals(first, navigator.closeTop(first.id))
        assertNull(navigator.closeTop())
        assertEquals("root", navigator.current.destination)
    }

    @Test
    fun reopeningAPageDoesNotReuseTheIdentityOfAnExitingEntry() {
        val navigator = Navigator("root")
        navigator.open("detail")
        val returning = navigator.current
        navigator.closeTop(returning.id)
        navigator.open("detail")

        assertTrue(navigator.current.id > returning.id)
        assertNull(navigator.closeTop(returning.id))
        assertEquals("detail", navigator.current.destination)
    }
}
