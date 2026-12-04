package com.nevoit.cirro.lyrics.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppleAlbumDescriptionTest {
    @Test
    fun richDescriptionRetainsBoldAndItalicAcrossParagraphsWhilePreviewIsPlain() {
        val html = "<p><b>Title</b> and <i>album</i>.</p>\n\nNext <b><i>both</i></b>."
        val rich = decodeRichAppleAlbumDescription(html)
        assertEquals("Title and album.\n\nNext both.", rich.text)
        assertEquals(rich.text, decodeAppleAlbumDescription(html))
        assertTrue(rich.spanStyles.any {
            it.item.fontWeight == FontWeight.Bold && rich.text.substring(it.start, it.end) == "Title"
        })
        assertTrue(rich.spanStyles.any {
            it.item.fontStyle == FontStyle.Italic && rich.text.substring(it.start, it.end) == "album"
        })
        assertTrue(rich.spanStyles.any {
            it.item.fontWeight == FontWeight.Bold && rich.text.substring(it.start, it.end) == "both"
        })
        assertTrue(rich.spanStyles.any {
            it.item.fontStyle == FontStyle.Italic && rich.text.substring(it.start, it.end) == "both"
        })
    }

    @Test
    fun plainParagraphsSurviveHtmlDecodingWithInlineFormatting() {
        assertEquals(
            "First paragraph with Short n’ Sweet.\n\nSecond paragraph & more.",
            decodeAppleAlbumDescription("First paragraph with <i>Short n’ Sweet</i>.\n\nSecond paragraph &amp; more."),
        )
    }

    @Test
    fun singleAndMultipleLineBreaksHaveOneBlankLine() {
        assertEquals(
            "第一段。\n\n第二段。\n\n第三段。",
            decodeAppleAlbumDescription("第一段。\r\n第二段。\r\n \r\n\r\n第三段。"),
        )
    }

    @Test
    fun htmlParagraphsAndSingleSentenceDescriptionsAreRetained() {
        assertEquals("First.\n\nSecond.", decodeAppleAlbumDescription("<p>First.</p><p>Second.</p>"))
        assertEquals("一句话简介。", decodeAppleAlbumDescription("一句话简介。"))
    }
}
