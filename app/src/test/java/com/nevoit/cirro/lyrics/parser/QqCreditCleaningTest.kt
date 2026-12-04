package com.nevoit.cirro.lyrics.parser

import com.nevoit.cirro.lyrics.model.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QqCreditCleaningTest {
    @Test fun littleCelebrityArtistFirstHeaderIsRemoved() {
        for (qrc in listOf(true, false)) {
            val header = if (qrc) {
                "[22,640]Gareth (22,487)Emery (509,50)- (559,0)Little (559,103)Celebrity(662,0)\n" +
                    "[662,304]Composed (662,51)by：(713,51)Anthony (764,51)Galatis(815,50)\n" +
                    "[11161,3765]Opening lyric(11161,3765)"
            } else {
                "[00:00.022]Gareth Emery - Little Celebrity\n" +
                    "[00:00.662]Composed by：Anthony Galatis\n[00:11.161]Opening lyric"
            }
            val lyrics = QrcLyricsParser.parse(
                "[ti:Little Celebrity]\n[ar:Gareth Emery]\n$header",
                translation = "[00:00.02]//\n[00:00.66]//\n[00:11.16]首句译文",
            ).getOrThrow()
            assertEquals(listOf("Opening lyric"), lyrics.lines.map { it.text })
            assertEquals("首句译文", lyrics.lines.single().translations.single().text)
        }
    }

    @Test fun artistFirstHeadersSupportHyphensInsideTheTitle() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Merry Christmas Mr. Lawrence - FYI]\n[ar:Utada]\n" +
                "[0,1000]Utada - Merry Christmas Mr. Lawrence - FYI(0,1000)\n" +
                "[1000,1000]Composed by：Writer(1000,1000)\n[2000,1000]Opening lyric(2000,1000)",
        ).getOrThrow()
        assertEquals(listOf("Opening lyric"), lyrics.lines.map { it.text })
    }

    @Test fun openingSungTitleWithTranslationRemainsAfterArtistFirstCredits() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Hello]\n[ar:Adele]\n[0,1000]Adele - Hello(0,1000)\n" +
                "[1000,1000]Composed by：Writer(1000,1000)\n" +
                "[2000,1000]Hello(2000,1000)\n[3000,1000]Next lyric(3000,1000)",
            translation = "[00:00.00]//\n[00:01.00]//\n[00:02.00]你好\n[00:03.00]下句译文",
        ).getOrThrow()
        assertEquals(listOf("Hello", "Next lyric"), lyrics.lines.map { it.text })
        assertEquals("你好", lyrics.lines.first().translations.single().text)
    }

    @Test fun bareTitleAndTitleWithAnotherArtistAreNotHeaders() {
        for (opening in listOf("Hello", "Someone Else - Hello", "Hello - Someone Else")) {
            val lyrics = QrcLyricsParser.parse(
                "[ti:Hello]\n[ar:Adele]\n[0,1000]$opening(0,1000)\n[1000,1000]Next lyric(1000,1000)",
                translation = "[00:00.00]你好",
            ).getOrThrow()
            assertEquals(listOf(opening, "Next lyric"), lyrics.lines.map { it.text })
            assertEquals("你好", lyrics.lines.first().translations.single().text)
        }
    }

    @Test fun wanFengCreditsDoNotStopAtTheKonghouPlayer() {
        val rows = listOf(
            0L to "晚风心里吹 - 李克勤",
            2031L to "词：邓澄/三石/彭圆圆",
            8125L to "键盘/吉他/贝斯：陈子龙",
            9343L to "箜篌：鲁璐 （新乡市非物质文化遗产-箜篌艺术传承人）",
            11882L to "录音：陈子龙",
            12491L to "混音/母带：Brian Paturalski",
            13304L to "OP：好乐无荒",
            13812L to "SP：索尼音乐版权代理（北京）有限公司",
            16249L to "（本作品声明：著作权权利保留，未经许可，不得使用）",
            18788L to "心中所属唯独你",
            21545L to "不管天似海深",
        )
        for (qrc in listOf(true, false)) {
            val body = rows.joinToString("\n") { (start, text) ->
                if (qrc) "[$start,1000]$text($start,1000)"
                else "[00:${start / 1000}.${(start % 1000).toString().padStart(3, '0')}]$text"
            }
            val lyrics = QrcLyricsParser.parse(
                "[ti:晚风心里吹（梦幻西游女儿村门派曲）]\n[ar:李克勤]\n$body",
                roman = "[16249,2538] (18686,101)\n[18788,2757]san (18788,784)zong (19572,320)",
            ).getOrThrow()
            assertEquals(listOf("心中所属唯独你", "不管天似海深"), lyrics.lines.map { it.text })
            assertEquals(18788L, lyrics.lines.first().startMs)
            assertEquals("san zong", lyrics.lines.first().romanizations.single().text)
        }
    }

    @Test fun sungTitlesAfterCreditsRemainInQrcAndOrdinaryLrc() {
        // QQ 541652736 and 612229950: the first sung line repeats the title after the credits.
        val tracks = listOf(
            Triple("take me by the hand", "Oklou/Bladee", 15980L),
            Triple("Baby Blue", "Daniel Caesar/Norwill Simmonds", 1570L),
        )
        for ((title, artist, start) in tracks) {
            for (qrc in listOf(true, false)) {
                fun row(time: Long, text: String): String = if (qrc) {
                    "[$time,500]$text($time,500)"
                } else {
                    "[00:${(time / 1000).toString().padStart(2, '0')}.${(time % 1000).toString().padStart(3, '0')}]$text"
                }
                val lyrics = QrcLyricsParser.parse(
                    listOf(
                        "[ti:$title]", "[ar:$artist]",
                        row(0, "$title - $artist"),
                        row(500, "Lyrics by：Writer"),
                        row(1000, "Composed by：Writer"),
                        row(start, title),
                        row(start + 1000, "Next lyric"),
                    ).joinToString("\n"),
                    translation = row(start, "首句译文"),
                    roman = row(start, "first line"),
                ).getOrThrow()
                assertEquals(listOf(title, "Next lyric"), lyrics.lines.map { it.text })
                assertEquals(start, lyrics.lines.first().startMs)
                assertEquals("首句译文", lyrics.lines.first().translations.single().text)
                assertEquals("first line", lyrics.lines.first().romanizations.single().text)
                if (qrc) assertEquals(start, lyrics.lines.first().syllables.single().startMs)
            }
        }
    }

    @Test fun sungTitleBeforeTrailingCreditsRemainsALyric() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Song]\n[ar:Artist]\n[0,1000]Opening(0,1000)\n" +
                "[1000,1000]Song(1000,1000)\n[2000,1000]作词：Writer(2000,1000)",
        ).getOrThrow()
        assertEquals(listOf("Opening", "Song"), lyrics.lines.map { it.text })
    }

    @Test fun hyphensInsideTheTitleDoNotStopHeaderCleaning() {
        val title = "Merry Christmas Mr. Lawrence - FYI"
        for (qrc in listOf(true, false)) {
            val texts = listOf(
                "$title - Utada",
                "Lyrics by：Ryuichi Sakamoto",
                "Composed by：Ryuichi Sakamoto",
                "Opening lyric",
            )
            val body = texts.mapIndexed { index, text ->
                if (qrc) "[${index * 1000},1000]$text(${index * 1000},1000)"
                else "[00:0$index.00]$text"
            }.joinToString("\n")
            val lyrics = QrcLyricsParser.parse("[ti:$title]\n[ar:Utada]\n$body").getOrThrow()
            assertEquals(listOf("Opening lyric"), lyrics.lines.map { it.text })
        }
    }

    @Test fun aliciaRoleLabelsAreRemovedFromQrcAndOrdinaryLrc() {
        val texts = listOf(
            "If I Ain't Got You - Alicia Keys/Usher",
            "Lyricist：Alicia Keys",
            "Composer：Alicia Keys",
            "Producer：Alicia Keys",
            "Some people live for the fortune",
        )
        for (qrc in listOf(true, false)) {
            val body = texts.mapIndexed { index, text ->
                if (qrc) "[${index * 6000},6000]$text(${index * 6000},6000)"
                else "[00:${(index * 6).toString().padStart(2, '0')}.00]$text"
            }.joinToString("\n")
            val lyrics = QrcLyricsParser.parse(
                "[ti:If I Ain't Got You]\n[ar:Alicia Keys/Usher]\n$body",
            ).getOrThrow()
            assertEquals(listOf(texts.last()), lyrics.lines.map { it.text })
            assertEquals(24000L, lyrics.lines.single().startMs)
        }
    }

    @Test fun roleLabelsInTheBodyRemainLyrics() {
        val lyrics = QrcLyricsParser.parse(
            "[0,1000]Opening(0,1000)\n[1000,1000]Lyricist: dreams(1000,1000)\n" +
                "[2000,1000]Composer: dreams(2000,1000)\n[3000,1000]Ordinary lyric(3000,1000)",
        ).getOrThrow()
        assertEquals(4, lyrics.lines.size)
    }

    @Test fun bareTitleBeforeCreditsDoesNotStopQqHeaderCleaning() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:]\n[ar:]\n[0,1545]坚强笨女人(0,1545)\n" +
                "[1545,1073]作词：姜欣欣(1545,1073)\n" +
                "[2618,783]作曲：姜欣欣(2618,783)\n" +
                "[3402,1069]出品：姜欣欣(3402,1069)\n" +
                "[4471,221326]出品公司：北京福盛天成文化传媒有限公司(4471,221326)\n" +
                "[21630,3000]无论道路有多么曲折(21630,3000)",
            track = LyricTrackRef("坚强笨女人", listOf("那艺娜")),
        ).getOrThrow()
        assertEquals(listOf("无论道路有多么曲折"), lyrics.lines.map { it.text })
        assertEquals(21630L, lyrics.lines.single().startMs)
        assertEquals(24630L, lyrics.lines.single().endMs)
    }

    @Test fun bareTitleWithoutCreditsRemainsALyric() {
        for (source in listOf(LyricsSource.QQ, LyricsSource.NETEASE)) {
            val lyrics = LrcLyricsParser.parse(
                "[00:00.00]坚强笨女人\n[00:02.00]普通歌词",
                source,
                track = LyricTrackRef("坚强笨女人", listOf("那艺娜")),
            ).getOrThrow()
            assertEquals(listOf("坚强笨女人", "普通歌词"), lyrics.lines.map { it.text })
        }
    }

    @Test fun qqBareTitleInBodyRemainsALyric() {
        val lyrics = QrcLyricsParser.parse(
            "[0,1000]普通歌词(0,1000)\n[1000,1000]坚强笨女人(1000,1000)\n" +
                "[2000,1000]作词：梦境(2000,1000)\n[3000,1000]普通歌词(3000,1000)",
            track = LyricTrackRef("坚强笨女人", listOf("那艺娜")),
        ).getOrThrow()
        assertEquals(4, lyrics.lines.size)
    }

    @Test fun artistAliasesWithSlashesDoNotBreakHeaderMatching() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Song]\n[ar:Artist (Alias One/Alias Two)/Guest]\n" +
                "[0,500]Song - Artist(0,500)\n[500,500]Lyrics by：Writer(500,500)\n[1000,1000]正文(1000,1000)",
        ).getOrThrow()
        assertEquals(listOf("正文"), lyrics.lines.map { it.text })
    }

    @Test fun worldsAwayLyricsByAndTranslationRightsHeaderAreRemoved() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Worlds Away]\n[ar:Dabin/Trella]\n" +
                "[159,602]Worlds Away - Dabin/Trella(159,602)\n" +
                "[761,770]Lyrics by：Annika Wells/Dabin Lee/Lindsey Nicole Sweat(761,770)\n" +
                "[1531,1177]正文(1531,1177)",
            translation = "[00:00.15]QQ音乐享有本翻译作品的著作权\n[00:00.76]//\n[00:01.53]译文",
        ).getOrThrow()
        assertEquals(listOf("正文"), lyrics.lines.map { it.text })
        assertEquals("译文", lyrics.lines.single().translations.single().text)
    }

    @Test fun deepestWaterAcceptsPrimaryArtistAndRemovesGeneratedTranslationNotice() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Deepest Water (feat. Syd Taylor)]\n[ar:Dabin/Syd Taylor]\n" +
                "[0,460]Deepest Water (feat. Syd Taylor) - Dabin(0,460)\n" +
                "[461,613]Lyrics by：Dabin Lee/John Christopher Gomez/Stephen James Gomez/Sydney Taylor(461,613)\n" +
                "[1076,1888]Oh oh oh oh(1076,1888)\n[3172,3346]正文(3172,3346)",
            translation = "[00:00.00]以下歌词翻译由文曲大模型提供\n[00:00.46]//\n[00:01.07]//\n[00:03.17]译文",
        ).getOrThrow()
        assertEquals(listOf("Oh oh oh oh", "正文"), lyrics.lines.map { it.text })
        assertTrue(lyrics.lines[0].translations.isEmpty())
        assertEquals("译文", lyrics.lines[1].translations.single().text)
    }

    @Test fun qqTranslationNoticesAreRemovedEvenWithoutOtherCredits() {
        for (notice in listOf("QQ音乐享有本翻译作品的著作权", "以下歌词翻译由文曲大模型提供")) {
            val lyrics = LrcLyricsParser.parse(
                "[00:01.00]开场\n[00:02.00]正文", LyricsSource.QQ,
                translation = "[00:01.00]$notice\n[00:02.00]译文",
            ).getOrThrow()
            assertTrue(lyrics.lines[0].translations.isEmpty())
            assertEquals("译文", lyrics.lines[1].translations.single().text)
        }
    }

    @Test fun creditWordsInBodyAndBracketedVocalsRemain() {
        val lyrics = QrcLyricsParser.parse(
            "[ti:Song]\n[ar:Artist]\n[0,1000]普通歌词(0,1000)\n" +
                "[1000,1000]Lyrics by：dreams(1000,1000)\n[2000,1000](Echo)(2000,1000)",
        ).getOrThrow()
        assertEquals(3, lyrics.lines.size)
        assertEquals("(Echo)", lyrics.lines.last().text)
    }
}
