package com.nevoit.cirro.lyrics.parser

import com.nevoit.cirro.lyrics.model.LyricsSource
import com.nevoit.cirro.lyrics.model.SyncLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrcLyricsParserTest {
    @Test fun currentTrackIdentifiesQqHeaderWhenTagsRetainAnOldTitle() {
        for (body in listOf(
            "[00:00.00]ICU - Phoebe Bridgers\n" +
                "[00:06.92]Composed by：Marshall Vore/Nicholas White/Phoebe Bridgers\n" +
                "[00:13.85]Laying down on the lawn",
            "[0,6920]ICU - Phoebe Bridgers(0,6920)\n" +
                "[6920,6930]Composed by：Marshall Vore/Nicholas White/Phoebe Bridgers(6920,6930)\n" +
                "[13850,3500]Laying down on the lawn(13850,3500)",
        )) {
            val lyrics = QrcLyricsParser.parse(
                "[ti:I See You]\n[ar:Phoebe Bridgers]\n$body",
                track = LyricTrackRef("ICU", listOf("Phoebe Bridgers")),
            ).getOrThrow()
            assertEquals(listOf("Laying down on the lawn"), lyrics.lines.map { it.text })
            assertEquals(13850L, lyrics.lines.single().startMs)
            assertEquals("I See You", lyrics.metadata.title)
        }
    }

    @Test fun timedWhitespaceDoesNotBecomeLyricsOrCompanionText() {
        val placeholder = "[1000,500] (1400,100)\n[2000,500]有效文本(2000,500)"
        val lyrics = QrcLyricsParser.parse(
            "[1000,500]首句(1000,500)\n[1500,500] (1900,100)\n[2000,500]下句(2000,500)",
            translation = placeholder,
            roman = placeholder,
        ).getOrThrow()
        assertEquals(listOf("首句", "下句"), lyrics.lines.map { it.text })
        assertTrue(lyrics.lines.first().translations.isEmpty())
        assertTrue(lyrics.lines.first().romanizations.isEmpty())
        assertEquals("有效文本", lyrics.lines.last().translations.single().text)
        assertEquals("有效文本", lyrics.lines.last().romanizations.single().text)
    }

    @Test fun untimedTextWithinAQrcRowIsPreserved() {
        val lyrics = QrcLyricsParser.parse("[1000,500]普通文本\n[2000,500]逐字(2000,500)").getOrThrow()
        assertEquals(listOf("普通文本", "逐字"), lyrics.lines.map { it.text })
        assertTrue(lyrics.lines.first().syllables.isEmpty())
    }

    @Test fun qqTagsIdentifyHeaderWhenPlaybackTitleHasDifferentVersionAnnotations() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Lemon (主题曲)]\n[ar:米津玄師 (よねづ けんし)]\n[al:Lemon]\n" +
                "[0,500]Lemon(0,100) - 米津玄師(100,400)\n[500,500]词：某某(500,500)\n" +
                "[1000,500]曲：某某(1000,500)\n[1500,500]正文(1500,500)",
            track = LyricTrackRef("Lemon（其他版本后缀）", listOf("米津玄師")),
        ).getOrThrow()
        assertEquals(listOf("正文"), lyrics.lines.map { it.text })
        assertEquals(1500L, lyrics.lines.single().syllables.single().startMs)
        assertEquals("Lemon (主题曲)", lyrics.metadata.title)
    }

    @Test fun qqHeaderAnchorsEnglishCreditsEvenWithoutChineseOrColons() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Hello]\n[ar:Adele]\n[0,1000]Hello - Adele(0,1000)\n" +
                "[1000,1000]Written by Adele(1000,1000)\n[2000,1000]Ordinary lyric(2000,1000)",
        ).getOrThrow()
        assertEquals(listOf("Ordinary lyric"), lyrics.lines.map { it.text })
    }

    @Test fun standaloneEnglishLyricAndMiddleCreditWordsArePreserved() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Song]\n[ar:Artist]\n[0,1000]Written by the pain(0,1000)\n" +
                "[1000,1000]Ordinary lyric(1000,1000)\n[2000,1000]制作：梦境(2000,1000)\n[3000,1000](Echo)(3000,1000)",
        ).getOrThrow()
        assertEquals(4, lyrics.lines.size)
        assertEquals("Written by the pain", lyrics.lines.first().text)
        assertEquals("(Echo)", lyrics.lines.last().text)
    }

    @Test fun placeholderTranslationAndRomanizationDoNotRenderOrBorrowNearbyText() {
        for (companion in listOf(
            "[00:01.00]译文\n[00:01.20] // \n[00:02.00]包含 // 的正文",
            "[1000,200]译文(1000,200)\n[1200,800] //(1200,800)\n[2000,1000]包含 // 的正文(2000,1000)",
        )) {
            val lyrics = QrcLyricsParser.parse(
                "[1000,200]One(1000,200)\n[1200,800]Two(1200,800)\n[2000,1000]Three(2000,1000)",
                translation = companion, roman = companion,
            ).getOrThrow()
            assertEquals("译文", lyrics.lines[0].translations.single().text)
            assertTrue(lyrics.lines[1].translations.isEmpty())
            assertTrue(lyrics.lines[1].romanizations.isEmpty())
            assertEquals("包含 // 的正文", lyrics.lines[2].translations.single().text)
        }
    }

    @Test fun qqOrdinaryLrcAlsoCleansHeadersAndTranslationPlaceholders() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Song (版本)]\n[ar:Artist]\n[00:00.00]Song - Artist\n" +
                "[00:01.00]Written by Someone\n[00:02.00]正文\n[00:03.00]下句",
            translation = "[00:02.00] // \n[00:03.00]译文",
        ).getOrThrow()
        assertEquals(listOf("正文", "下句"), lyrics.lines.map { it.text })
        assertTrue(lyrics.lines[0].translations.isEmpty())
        assertEquals("译文", lyrics.lines[1].translations.single().text)
    }

    @Test fun preservesAbsoluteWordTimesAndGaps() {
        val lyrics = QrcLyricsParser.parse("[1000,1000] 你(1100,200) 好 (1500,300)").getOrThrow()
        val line = lyrics.lines.single()
        assertEquals("你 好", line.text)
        assertEquals(line.text, line.syllables.joinToString("") { it.text })
        assertEquals(listOf(1100L, 1500L), line.syllables.map { it.startMs })
        assertEquals(listOf(1300L, 1800L), line.syllables.map { it.endMs })
        assertEquals(2000L, line.endMs)
        assertEquals(SyncLevel.SYLLABLE, lyrics.syncLevel)
        assertEquals(LyricsSource.QQ, lyrics.source)
    }

    @Test fun appliesOffsetAndMergesLrcAndQrcCompanions() {
        val lyrics = QrcLyricsParser.parse(
            "[offset:100]\n[1000,500]Hello(1000,500)",
            translation = "[offset:100]\n[00:01.00]你好",
            roman = "[offset:100]\n[1000,500]he(1000,200)llo(1200,300)",
        ).getOrThrow()
        val line = lyrics.lines.single()
        assertEquals(900L, line.startMs)
        assertEquals(900L, line.syllables.single().startMs)
        assertEquals(1400L, line.endMs)
        assertEquals(1400L, line.syllables.single().endMs)
        assertEquals("你好", line.translations.single().text)
        assertEquals("hello", line.romanizations.single().text)
    }

    @Test fun filtersCreditsAndAcceptsOrdinaryLrc() {
        val qrc = QrcLyricsParser.parse("[0,500]词：(0,200)某某(200,300)\n[1000,500]歌词(1000,500)").getOrThrow()
        assertEquals("歌词", qrc.lines.single().text)
        val lrc = QrcLyricsParser.parse("[00:01.00]歌词\n[00:02.00]下一行").getOrThrow()
        assertEquals(SyncLevel.LINE, lrc.syncLevel)
        assertEquals(2, lrc.lines.size)
        assertTrue(lrc.lines.all { it.syllables.isEmpty() })
    }

    @Test fun doesNotAttachDistantTranslation() {
        val line = QrcLyricsParser.parse("[1000,500]词(1000,500)", "[00:05.00]其他行").getOrThrow().lines.single()
        assertTrue(line.translations.isEmpty())
    }

    @Test fun positiveOffsetClipsRatherThanExtendingTheLine() {
        val line = QrcLyricsParser.parse("[offset:1500]\n[1000,1000]词(1000,1000)").getOrThrow().lines.single()
        assertEquals(0L, line.startMs)
        assertEquals(500L, line.endMs)
        assertEquals(500L, line.syllables.single().endMs)
    }

    @Test fun negativeOffsetDelaysBothRowsAndAbsoluteWordTimes() {
        val line = QrcLyricsParser.parse("[offset:-250]\n[1000,500]词(1000,500)")
            .getOrThrow().lines.single()
        assertEquals(1250L, line.startMs)
        assertEquals(1750L, line.endMs)
        assertEquals(1250L, line.syllables.single().startMs)
        assertEquals(1750L, line.syllables.single().endMs)
    }

    @Test fun ordinaryQqLrcAppliesTheSameOffsetDirection() {
        val lyrics = QrcLyricsParser.parse("[offset:100]\n[00:01.00]词\n[00:02.00]下句").getOrThrow()
        assertEquals(SyncLevel.LINE, lyrics.syncLevel)
        assertEquals(listOf(900L, 1900L), lyrics.lines.map { it.startMs })
        assertEquals(1900L, lyrics.lines.first().endMs)
    }

    @Test fun lrcOffsetAlsoMovesInlineWordsAndTheirCompanionText() {
        for (source in listOf(LyricsSource.NETEASE, LyricsSource.QQ)) {
            val lyrics = LrcLyricsParser.parse(
                "[offset:100]\n[00:01.00]<00:01.20>首<00:01.80>句\n[00:03.00]下句",
                source,
                translation = "[offset:100]\n[00:01.00]First line",
            ).getOrThrow()
            assertEquals(listOf(900L, 2900L), lyrics.lines.map { it.startMs })
            val line = lyrics.lines.first()
            assertEquals(listOf(1100L, 1700L), line.syllables.map { it.startMs })
            assertEquals(listOf(1700L, 2900L), line.syllables.map { it.endMs })
            assertEquals("First line", line.translations.single().text)
        }
    }
}
