package com.nevoit.cirro.lyrics.data

import com.nevoit.cirro.lyrics.model.LyricLine
import com.nevoit.cirro.lyrics.model.LyricMetadata
import com.nevoit.cirro.lyrics.model.LyricTranslatedText
import com.nevoit.cirro.lyrics.model.Lyrics
import com.nevoit.cirro.lyrics.model.LyricsSource
import com.nevoit.cirro.lyrics.model.SyncLevel
import com.nevoit.cirro.lyrics.parser.LrcLyricsParser
import com.nevoit.cirro.lyrics.parser.QrcLyricsParser
import com.nevoit.cirro.playback.PlayerLyricsPanelState
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsNormalizationTest {
    @Test
    fun singleLineNoticesUseTheUnavailablePlayerStateForEverySource() {
        for (source in LyricsSource.entries) {
            for (text in listOf("此歌曲为没有填词的纯音乐，请您欣赏", "纯音乐，请欣赏", "[純音樂，請欣賞]")) {
                val original = lyrics(text).copy(source = source)
                val normalized = original.normalizeInstrumentalPlaceholder()
                assertTrue(normalized.instrumental)
                assertTrue(normalized.lines.isEmpty())
                assertEquals(original.source, normalized.source)
                assertEquals(original.metadata, normalized.metadata)
                val state = PlayerLyricsPanelState(selected = false, Result.success(normalized))
                assertFalse(state.hasLyrics)
                assertFalse(state.canToggle)
                assertFalse(state.showPanel)
            }
        }
    }

    @Test
    fun emptyTimestampsAndCompanionTextDoNotCountAsMainLyrics() {
        val inputs = listOf(
            LrcLyricsParser.parse(
                "[00:00.00]\n[00:01.00]纯音乐，请欣赏\n[00:03.00]",
                LyricsSource.NETEASE,
                translation = "[00:01.00]Instrumental",
            ),
            QrcLyricsParser.parse("[1000,1000]纯音乐(1000,500)，请欣赏(1500,500)"),
            LrcLyricsParser.parsePlain("\n  纯音乐，请欣赏  \n", LyricsSource.NETEASE),
        )
        for (input in inputs) {
            val normalized = input.getOrThrow().normalizeInstrumentalPlaceholder()
            assertTrue(normalized.instrumental)
            assertTrue(normalized.lines.isEmpty())
        }
    }

    @Test
    fun multipleMainLinesArePreservedEvenWhenTheyContainTheKeyword() {
        for (texts in listOf(listOf("纯音乐，请欣赏", "正文"), listOf("纯音乐，请欣赏", "纯音乐，请欣赏"))) {
            val original = lyrics(*texts.toTypedArray())
            assertSame(original, original.normalizeInstrumentalPlaceholder())
        }
    }

    @Test
    fun ordinaryLyricsAndKeywordsOnlyInTranslationsArePreserved() {
        val original = lyrics("请您欣赏").let { lyrics ->
            lyrics.copy(lines = lyrics.lines.map { it.copy(translations = listOf(LyricTranslatedText("纯音乐"))) })
        }
        assertSame(original, original.normalizeInstrumentalPlaceholder())
        val empty = original.copy(lines = emptyList())
        assertSame(empty, empty.normalizeInstrumentalPlaceholder())
    }

    @Test
    fun serializedLyricsWithAnExplicitFalseFlagAreStillRecognized() {
        val original = lyrics("这是一首纯音乐，请欣赏")
        val json = Json { encodeDefaults = true }
        val cached = json.decodeFromString(Lyrics.serializer(), json.encodeToString(Lyrics.serializer(), original))
        assertFalse(cached.instrumental)
        val normalized = cached.normalizeInstrumentalPlaceholder()
        assertTrue(normalized.instrumental)
        assertTrue(normalized.lines.isEmpty())
        assertSame(normalized, normalized.normalizeInstrumentalPlaceholder())
    }

    private fun lyrics(vararg texts: String) = Lyrics(
        source = LyricsSource.NETEASE,
        lines = texts.mapIndexed { index, text ->
            LyricLine(startMs = index * 1000L, endMs = (index + 1) * 1000L, text = text)
        },
        syncLevel = SyncLevel.LINE,
        metadata = LyricMetadata(title = "Song", artist = "Artist"),
    )
}
