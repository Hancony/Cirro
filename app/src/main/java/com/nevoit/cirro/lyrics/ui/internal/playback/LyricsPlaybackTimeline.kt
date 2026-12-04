package com.nevoit.cirro.lyrics.ui.internal.playback

import androidx.compose.runtime.mutableStateOf
import com.nevoit.cirro.lyrics.core.model.SyncedLyrics
import com.nevoit.cirro.lyrics.core.model.karaoke.KaraokeLine
import com.nevoit.cirro.lyrics.ui.internal.effects.LyricsTextEffects
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLine
import com.nevoit.cirro.lyrics.ui.preparation.PreparedLyrics
import com.nevoit.cirro.lyrics.ui.preparation.PreparedRow

/** Sorted boundary cursor: constant work between events, binary search on seeks. */
internal class BoundaryCursor(private val times: IntArray) {
    var index = -1
        private set

    private var previous = Int.MIN_VALUE

    fun advance(time: Int): Boolean {
        val old = index
        if (time < previous || time.toLong() - previous > 1000L) {
            var low = 0
            var high = times.size
            while (low < high) {
                val mid = (low + high) ushr 1
                if (times[mid] <= time) low = mid + 1 else high = mid
            }
            index = low - 1
        } else {
            while (index + 1 < times.size && times[index + 1] <= time) index++
        }
        previous = time
        return old != index
    }
}

private class TimelineBoundary {
    val startingLines = mutableListOf<Int>()
    val endingLines = mutableListOf<Int>()
    val startingRows = mutableListOf<PreparedRow>()
    val endingRows = mutableListOf<PreparedRow>()
    val showingLines = mutableListOf<PreparedLine>()
    val hidingLines = mutableListOf<PreparedLine>()
    val startingInterludes = mutableListOf<Int>()
    val endingInterludes = mutableListOf<Int>()
}

internal class LyricsPlaybackTimeline(
    lyrics: SyncedLyrics,
    prepared: PreparedLyrics,
    earlyLineSwitchMillis: Int = DefaultEarlyLineSwitchMillis,
) {
    init {
        require(earlyLineSwitchMillis >= 0)
    }

    companion object {
        // Follow and backing-vocal layout move together; syllable clocks keep their source times.
        const val DefaultEarlyLineSwitchMillis = 150
        private const val FirstWordGapThresholdMillis = 200L
    }
    val state = LyricsPlaybackState(prepared, lyrics.predictiveTiming)
    private val boundaries: IntArray
    private val focusStates: List<FocusState>
    private val activeRows: List<List<PreparedRow>>
    private val endingRows: List<List<PreparedRow>>
    private val visibleLines: List<List<PreparedLine>>
    private val hidingLines: List<List<PreparedLine>>
    private val accompaniment =
        prepared.allLines.filter { it.source is KaraokeLine.AccompanimentKaraokeLine }
    private val allRows = prepared.rows
    private val mainRows = prepared.lines.map { it?.rows.orEmpty() }
    private val showingLines: List<List<PreparedLine>>
    private var previousRows: List<PreparedRow> = emptyList()
    private val cursor: BoundaryCursor
    private var previousTime = Int.MIN_VALUE
    private var initialized = false
    private val minimumInterludeMillis = AppleLyricsTiming.MinimumInstrumentalMillis
    private val vocalOwners = buildMap<PreparedLine, Int> {
        fun register(line: PreparedLine, owner: Int) {
            if (line.source is KaraokeLine.AccompanimentKaraokeLine) put(line, owner)
            line.before.forEach { register(it, owner) }
            line.after.forEach { register(it, owner) }
        }
        prepared.lines.forEachIndexed { index, line -> line?.let { register(it, index) } }
    }
    private val backgroundRows = vocalOwners.flatMap { (line, owner) -> line.rows.map { it to owner } }.toMap()
    private var selectedVocals: List<Int>? = null
    private val appleManager = if (lyrics.predictiveTiming) {
        val timed = buildList {
            var previousEnd = 0
            lyrics.lines.forEachIndexed { index, line ->
                if (prepared.lines[index] in prepared.embeddedLines) return@forEachIndexed
                val main = line as? KaraokeLine.MainKaraokeLine
                val backgroundEnd = main?.accompanimentLines?.maxOfOrNull { it.end }
                val end = maxOf(line.end, backgroundEnd ?: line.end)
                if (line.start.toLong() - previousEnd > minimumInterludeMillis) {
                    add(AppleTimedLine(
                        index,
                        (previousEnd.toDouble() + if (isEmpty()) 0 else AppleLyricsTiming.InstrumentalStartOffsetMillis) / 1000.0,
                        line.start / 1000.0,
                        instrumental = true,
                    ))
                }
                add(AppleTimedLine(index, line.start / 1000.0, end / 1000.0,
                    (main?.primaryVocalsEnd ?: line.end) / 1000.0, backgroundEnd?.div(1000.0),
                    canPredictEnd = (line as? KaraokeLine)?.let { vocal ->
                        vocal.hasSyllableTiming && vocal.syllables.any {
                            it.content.isNotBlank() && it.end > it.start
                        }
                    } == true))
                previousEnd = end
            }
        }
        AppleLyricsTimeManager(timed, finish = { index ->
            prepared.lines[index]?.rows?.forEach {
                val row = state.row(it)
                if (row.finishAt.value == null) row.finishAt.value = row.time.intValue
            }
        })
    } else null
    val focus = mutableStateOf(FocusState(0, emptyList(), null, false))
    val introEnd: Int
    val interludeEnds: IntArray
    val interludeStarts: IntArray

    fun hasInterlude(index: Int): Boolean {
        if (index == 0) return introEnd > minimumInterludeMillis
        val offset = if (appleManager != null) AppleLyricsTiming.InstrumentalStartOffsetMillis else 0
        return interludeEnds[index].toLong() - interludeStarts[index] > minimumInterludeMillis - offset
    }

    fun breathingEnd(index: Int): Int {
        val end = interludeEnds[index]
        return if (appleManager != null) AppleLyricsTiming.instrumentalVisualEndMillis(end) else end
    }

    init {
        val lines = lyrics.lines
        val starts =
            IntArray(lines.size) { index ->
                val line = lines[index]
                minOf(
                    line.start,
                    (line as? KaraokeLine.MainKaraokeLine)?.accompanimentLines?.minOfOrNull {
                        it.start
                    } ?: line.start,
                )
            }
        val ends =
            IntArray(lines.size) { index ->
                val line = lines[index]
                maxOf(
                    line.end,
                    (line as? KaraokeLine.MainKaraokeLine)?.accompanimentLines?.maxOfOrNull {
                        it.end
                    } ?: line.end,
                )
            }
        interludeEnds = starts
        introEnd = starts.firstOrNull() ?: 0
        interludeStarts = IntArray(lines.size) {
            if (it > 0) ends[it - 1] + if (lyrics.predictiveTiming) AppleLyricsTiming.InstrumentalStartOffsetMillis else 0
            else 0
        }
        val events = sortedMapOf<Int, TimelineBoundary>()
        fun at(time: Int) = events.getOrPut(time) { TimelineBoundary() }
        at(Int.MIN_VALUE)
        at(0)
        val embedded = BooleanArray(lines.size) { prepared.lines[it] in prepared.embeddedLines }
        for (index in lines.indices) {
            // Nested vocals share the owner's focus lifetime and list item. Their own end
            // must not change the list's focus range or restart automatic scrolling.
            if (embedded[index]) continue
            at(starts[index])
            if (ends[index] > starts[index]) {
                at(starts[index]).startingLines.add(index)
                at(ends[index]).endingLines.add(index)
            }
            if (index > 0 && starts[index].toLong() - ends[index - 1] > minimumInterludeMillis) {
                at(ends[index - 1]).startingInterludes.add(index)
                at(starts[index]).endingInterludes.add(index)
            }
        }
        for (row in allRows) for (window in row.windows) {
            at(window.start).startingRows.add(row)
            at(window.end).endingRows.add(row)
        }
        for (line in accompaniment) {
            at(line.visibilityStart).showingLines.add(line)
            at(line.visibilityEnd).hidingLines.add(line)
        }

        // Resolve accompaniment anchors once; nested lines already extend their parent's interval.
        val mainIndices =
            lines.indices
                .filter { lines[it] !is KaraokeLine.AccompanimentKaraokeLine }
                .sortedBy { lines[it].start }
        val anchors = IntArray(lines.size) { it }
        for (index in lines.indices) if (
            lines[index] is KaraokeLine.AccompanimentKaraokeLine && mainIndices.isNotEmpty()
        ) {
            var low = 0
            var high = mainIndices.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (lines[mainIndices[middle]].start < lines[index].start) low = middle + 1
                else high = middle
            }
            val before = mainIndices[(low - 1).coerceAtLeast(0)]
            val after = mainIndices[low.coerceAtMost(mainIndices.lastIndex)]
            anchors[index] =
                if (
                    kotlin.math.abs(lines[before].start.toLong() - lines[index].start) <=
                        kotlin.math.abs(lines[after].start.toLong() - lines[index].start)
                )
                    before
                else after
        }
        val future = lines.indices.filter { !embedded[it] }.sortedBy { starts[it] }
        var next = 0
        val focused = sortedSetOf<Int>()
        val counts = IntArray(lines.size)
        fun changeFocus(index: Int, delta: Int) {
            counts[index] += delta
            if (counts[index] > 0) focused.add(index) else focused.remove(index)
        }
        val rows = linkedSetOf<PreparedRow>()
        val visible = linkedSetOf<PreparedLine>()
        val interludes = sortedSetOf<Int>()
        val focusIntervals = mutableListOf<FocusState>()
        val rowIntervals = mutableListOf<List<PreparedRow>>()
        val visibleIntervals = mutableListOf<List<PreparedLine>>()
        var focusedIndices: List<Int> = emptyList()
        var rowSnapshot: List<PreparedRow> = emptyList()
        var visibleSnapshot: List<PreparedLine> = emptyList()
        var previousFirst = -1
        var firstChangedAt = Int.MIN_VALUE
        for ((time, event) in events) {
            for (index in event.endingLines) {
                changeFocus(index, -1)
                if (anchors[index] != index) changeFocus(anchors[index], -1)
            }
            for (index in event.startingLines) {
                changeFocus(index, 1)
                if (anchors[index] != index) changeFocus(anchors[index], 1)
            }
            if (event.endingLines.isNotEmpty() || event.startingLines.isNotEmpty())
                focusedIndices = focused.toList()
            while (next < future.size && starts[future[next]] <= time) next++
            interludes.removeAll(event.endingInterludes.toSet())
            interludes.addAll(event.startingInterludes)
            val first =
                focused.firstOrNull() ?: future.getOrNull(next) ?: lines.lastIndex.coerceAtLeast(0)
            if (first != previousFirst) {
                firstChangedAt = time
                previousFirst = first
            }
            val firstWordStart = (lines.getOrNull(first) as? KaraokeLine)
                ?.syllables?.firstOrNull { it.content.isNotBlank() }?.start
            focusIntervals.add(
                FocusState(
                    first,
                    focusedIndices,
                    interludes.firstOrNull(),
                    introEnd > minimumInterludeMillis && time >= 0 && time < introEnd,
                    // Keep the decision tied to the line change, even after the first word starts.
                    firstWordStartsLater = firstChangedAt != Int.MIN_VALUE &&
                        firstWordStart != null &&
                        firstWordStart.toLong() - firstChangedAt >= FirstWordGapThresholdMillis,
                )
            )
            if (event.startingRows.isNotEmpty() || event.endingRows.isNotEmpty()) {
                rows.removeAll(event.endingRows.toSet())
                rows.addAll(event.startingRows)
                rowSnapshot = rows.toList()
            }
            rowIntervals.add(rowSnapshot)
            if (event.showingLines.isNotEmpty() || event.hidingLines.isNotEmpty()) {
                visible.removeAll(event.hidingLines.toSet())
                visible.addAll(event.showingLines)
                visibleSnapshot = visible.toList()
            }
            visibleIntervals.add(visibleSnapshot)
        }
        val actualBoundaries = events.keys.toIntArray()
        data class EarlySwitch(val previous: Int, val next: Int, val until: Int, val layoutIndices: List<Int>)
        val earlySwitches = sortedMapOf<Int, EarlySwitch>()
        var previousChange = Int.MIN_VALUE
        for (index in 1 until focusIntervals.size) {
            val previous = focusIntervals[index - 1].firstIndex
            val nextLine = focusIntervals[index].firstIndex
            if (previous == nextLine) continue
            val handoff = actualBoundaries[index]
            val nextWord = (lines.getOrNull(nextLine) as? KaraokeLine)
                ?.syllables?.firstOrNull { it.content.isNotBlank() }?.start
                ?: lines.getOrNull(nextLine)?.start
            val gap = nextWord?.toLong()?.minus(handoff)
            if (!lyrics.predictiveTiming && earlyLineSwitchMillis > 0 && nextLine > previous &&
                lines.getOrNull(previous) !is KaraokeLine.AccompanimentKaraokeLine &&
                lines.getOrNull(nextLine) !is KaraokeLine.AccompanimentKaraokeLine &&
                gap != null && gap in 0 until FirstWordGapThresholdMillis
            ) {
                // Clamp to the preceding follow interval so short lines cannot be skipped.
                val early = maxOf(
                    handoff.toLong() - earlyLineSwitchMillis,
                    previousChange.toLong() + 1,
                    starts[previous].toLong() + 1,
                    0L,
                )
                if (early < handoff) earlySwitches[early.toInt()] = EarlySwitch(
                    previous, nextLine, handoff, focusIntervals[index].allIndices,
                )
            }
            previousChange = handoff
        }
        boundaries = (events.keys + earlySwitches.keys).sorted().toIntArray()
        val sourceIntervals = IntArray(boundaries.size)
        var actual = 0
        var early: EarlySwitch? = null
        focusStates = boundaries.mapIndexed { index, time ->
            while (actual + 1 < actualBoundaries.size && actualBoundaries[actual + 1] <= time) actual++
            sourceIntervals[index] = actual
            if (early?.let { time >= it.until } == true) early = null
            earlySwitches[time]?.let { early = it }
            val original = focusIntervals[actual]
            val transition = early?.takeIf { original.firstIndex == it.previous }
            if (transition == null) original else original.copy(
                followIndex = transition.next,
                layoutIndices = transition.layoutIndices,
                firstWordStartsLater = false,
            )
        }
        activeRows = sourceIntervals.map { rowIntervals[it] }
        visibleLines = sourceIntervals.mapIndexed { index, source ->
            val focus = focusStates[index]
            if (focus.layoutIndices == focus.allIndices) visibleIntervals[source] else {
                visibleIntervals[source].filter { vocal ->
                    val owner = vocalOwners[vocal]
                    owner !in focus.allIndices || owner in focus.layoutIndices
                }
            }
        }
        // Synthetic follow boundaries must not replay actual word/visibility boundary events.
        endingRows = boundaries.map { events[it]?.endingRows.orEmpty() }
        hidingLines = visibleLines.mapIndexed { index, visible ->
            visibleLines.getOrNull(index - 1).orEmpty().filter { it !in visible }
        }
        showingLines = visibleLines.mapIndexed { index, visible ->
            val previous = visibleLines.getOrNull(index - 1).orEmpty()
            visible.filter { it !in previous }
        }
        cursor = BoundaryCursor(boundaries)
    }

    fun update(time: Int, discontinuity: Boolean = false, waitForBackgroundVocals: Boolean = false) {
        val drawTime = if (appleManager != null && initialized && !discontinuity &&
            time < previousTime && previousTime.toLong() - time < 500L) previousTime else time
        val seek = discontinuity || !initialized || drawTime < previousTime || drawTime.toLong() - previousTime > 1000L
        val previousIndex = cursor.index
        if (cursor.advance(drawTime) || seek) {
            val index = cursor.index.coerceAtLeast(0)
            if (seek) {
                state.motionRevision.intValue++
                // Seeking changes static rows too, including rows skipped entirely.
                for (row in allRows) {
                    state.row(row).time.intValue = staticTime(row, drawTime)
                    state.row(row).finishAt.value = null
                }
                if (appleManager == null) {
                    for (line in accompaniment) state.line(line).visible.value = false
                    for (line in visibleLines[index]) state.line(line).visible.value = true
                }
            } else {
                for (boundary in previousIndex + 1..index) {
                    for (row in endingRows[boundary]) {
                        if (appleManager == null || backgroundRows[row]?.let { it in selectedVocals.orEmpty() } != false)
                            state.row(row).time.intValue = staticTime(row, drawTime)
                    }
                    if (appleManager == null) {
                        for (line in hidingLines[boundary]) state.line(line).visible.value = false
                        for (line in showingLines[boundary]) state.line(line).visible.value = true
                    }
                }
            }
            previousRows = activeRows[index]
            if (appleManager == null) focus.value = focusStates[index]
        }
        if (appleManager != null) {
            if (!initialized || discontinuity) appleManager.jump(time / 1000.0)
            else appleManager.update(time / 1000.0, waitForBackgroundVocals)
            val nextFocus = appleManager.focus()
            val selected = nextFocus.allIndices
            if (seek) {
                val sweepTime = drawTime.toLong() + LyricsTextEffects.HeadstartMillis
                for ((index, rows) in mainRows.withIndex()) for (row in rows) {
                    state.row(row).sweepSelectedAt.intValue =
                        if (index in selected || sweepTime >= row.sweepEnd) Int.MIN_VALUE else Int.MAX_VALUE
                }
            }
            if (selectedVocals != selected || discontinuity) {
                val previous = selectedVocals.orEmpty()
                if (!seek) for (index in previous) if (index !in selected) {
                    for (row in mainRows[index]) {
                        // A selected row can lose focus before its first syllable becomes eligible.
                        val start = row.sweepStarts.firstOrNull() ?: row.start
                        if (drawTime.toLong() + LyricsTextEffects.HeadstartMillis < start) {
                            state.row(row).sweepSelectedAt.intValue = Int.MAX_VALUE
                        }
                    }
                }
                for ((line, owner) in vocalOwners) state.line(line).visible.value = owner in selected
                for (index in selected) if (discontinuity || index !in previous) {
                    for (row in mainRows[index]) {
                        val rowPlayback = state.row(row)
                        rowPlayback.finishAt.value = null
                        if (!seek) rowPlayback.sweepSelectedAt.intValue = drawTime
                    }
                }
                selectedVocals = selected
            }
            focus.value = nextFocus
        }
        for (row in previousRows) {
            if (appleManager == null || backgroundRows[row]?.let { it in selectedVocals.orEmpty() } != false)
                state.row(row).time.intValue = drawTime
        }
        previousTime = drawTime
        initialized = true
    }

    private fun staticTime(row: PreparedRow, time: Int): Int =
        when {
            time.toLong() + LyricsTextEffects.HeadstartMillis < row.start -> Int.MIN_VALUE
            time >= row.end -> Int.MAX_VALUE
            else -> time
        }
}
