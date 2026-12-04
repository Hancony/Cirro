package com.nevoit.cirro.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class NcmImageLoaderTest {
    @Test
    fun searchThumbnailDoesNotLimitTheDetailHeaderResolution() {
        val result = sizedCoverUrl(
            "https://p1.music.126.net/cover.jpg?imageView=1&type=webp&thumbnail=215y215#cover",
            1024,
        ).toHttpUrl()
        assertEquals("1024y1024", result.queryParameter("thumbnail"))
        assertEquals("1", result.queryParameter("imageView"))
        assertEquals("webp", result.queryParameter("type"))
        assertEquals("cover", result.fragment)
    }

    @Test
    fun explicitSizeAlsoOverridesAConflictingThumbnail() {
        val result = sizedCoverUrl(
            "https://p2.music.126.net/cover.jpg?thumbnail=215y215&param=512y512", 1024,
        ).toHttpUrl()
        assertEquals("512y512", result.queryParameter("thumbnail"))
        assertEquals("512y512", result.queryParameter("param"))
        val explicit = "https://p2.music.126.net/cover.jpg?param=384y384"
        assertEquals(explicit, sizedCoverUrl(explicit, 1024))
    }

    @Test
    fun otherHostsAndLocalImagesKeepTheirOriginalParameters() {
        for (url in listOf(
            "https://example.com/cover.jpg?thumbnail=215y215",
            "https://126.net.example.com/cover.jpg?thumbnail=215y215",
            "file:///data/user/0/cirro/cover.jpg",
        )) assertEquals(url, sizedCoverUrl(url, 1024))
    }
}
