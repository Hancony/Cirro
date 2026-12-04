package com.nevoit.cirro.lyrics.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import com.nevoit.cirro.playback.PlaybackConnection
import com.nevoit.cirro.playback.PlaybackState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 歌词的播放位置：**逐帧**、且**只许前进**。
 *
 * ## 为什么不直接把 `PlaybackState.positionMs` 喂给歌词
 *
 * 那个位置有两个毛病，都会让歌词"突然跳回去一点"：
 *
 * 1. **太粗**：它是 2Hz 采样 + 事件驱动，逐字擦除需要逐帧的精度；
 * 2. **会倒退**：重新缓冲、以及事件回调与 500ms 轮询的时序错位，都会让某次采样比上一次小。
 *
 * 第 2 条对参考库尤其致命——`LyricsPlaybackTimeline.update()` 把"时间比上一次小"一律当成
 * seek（`val seek = ... || time < previousTime || ...`），于是一次几毫秒的采样抖动会触发
 * 整条时间轴的全量重算，视觉上就是猛地跳一下。
 *
 * ## 做法
 *
 * 采样之间按播放速率逐帧推进，普通位置误差逐帧校正。
 * [PlaybackState.discontinuity] 变化时立即对齐，未标记的曲尾循环也可以回到曲首。
 *
 * 返回值供 `KaraokeLyricsView(currentPosition = { it.intValue })` 使用——**读的地方在绘制期，
 * 千万不要在组合期读它**，否则整个歌词页每帧重组。
 */
@Composable
internal fun rememberLyricsPosition(connection: PlaybackConnection): LyricsPlaybackClock {
    // 初值直接取播放器的当前位置，**别从 0 起**。从 0 起的话时间轴会先按 0 建立，
    // 等第一个采样到了才跳到真值——那期间 scene 就绪、列表按「第一行」算出落点，
    // 于是画面停在顶部再滚一下。`state` 是 StateFlow，组合期读 `.value` 是同步快照；
    // 光标（`LyricsPositionCursor`）首次采样本就直接采纳，所以这里的种子不会跟它打架。
    val position =
        remember(connection) {
            LyricsPlaybackClock(
                connection.state.value.positionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            )
        }
    LaunchedEffect(connection) {
        val cursor = LyricsPositionCursor()
        var frames: Job? = null
        connection.state.collect { sample ->
            val current = cursor.advance(sample, SystemClock.uptimeMillis())
            Snapshot.withMutableSnapshot {
                position.revision.longValue = sample.discontinuity
                position.position.intValue = current
            }
            if (!sample.isPlaying || cursor.atEnd) {
                frames?.cancel()
                frames = null
            } else if (frames?.isActive != true) {
                frames = launch {
                    while (!cursor.atEnd) {
                        withFrameNanos {
                            position.position.intValue = cursor.positionAt(SystemClock.uptimeMillis())
                        }
                    }
                }
            }
        }
    }
    return position
}

internal class LyricsPlaybackClock(initialPosition: Int) : IntState {
    val position = mutableIntStateOf(initialPosition)
    val revision = mutableLongStateOf(0L)
    val discontinuity: Long get() = revision.longValue
    override val intValue: Int get() = position.intValue
}

/**
 * 把播放器报的位置整形成一个只许前进的时间。
 *
 * 两条规则必须成对出现，缺一个都会坏：
 * - **只钳制不放行**：拖进度条 / 单曲循环 / 切歌之后，回退被丢掉，歌词永远卡在原地；
 * - **只放行不钳制**：采样一抖画面就跟着往回跳（就是我们要治的那个毛病）。
 *
 * 抄的是参考库作者 sample 里的 `PlaybackPositionCursor`（库本体不管这件事，
 * 它把"喂进来的时间必须单调"当成调用方的契约）。
 */
internal class LyricsPositionCursor {
    private var sample: PlaybackState? = null
    private var anchorTime = 0L
    private var anchorPosition = 0.0
    private var error = 0.0
    private var correctionMillis = 1.0
    private var previous = 0
    private var end = Int.MAX_VALUE
    val atEnd: Boolean get() = previous >= end

    fun advance(sample: PlaybackState, nowMillis: Long): Int {
        val old = this.sample
        val nextEnd = sample.durationMs.takeIf { it > 0L }?.coerceAtMost(Int.MAX_VALUE.toLong())
            ?.toInt() ?: Int.MAX_VALUE
        val elapsed = if (sample.isPlaying) (nowMillis - sample.sampledAtMillis).coerceAtLeast(0L) else 0L
        val speed = sample.playbackSpeed.toDouble()
        val advance = elapsed * speed
        val reported = (sample.positionMs + advance).coerceIn(0.0, nextEnd.toDouble())
        // A delayed speed change applies from its sample time, without rewinding a displayed frame.
        val predicted = (if (sample.isPlaying && old != null &&
            (!old.isPlaying || old.playbackSpeed != sample.playbackSpeed)
        ) {
            estimate(nowMillis - elapsed) + advance
        } else {
            estimate(nowMillis)
        }).coerceAtLeast(previous.toDouble()).coerceAtMost(nextEnd.toDouble())

        // 控制器有可能先发循环 / 换曲事件、隔一拍才发第一个位置采样（那一刻还没打上标记），
        // 于是"从曲尾跳回曲首"看起来像一次非法回退。单独放行这一种：只认「从结尾退到开头」，
        // 且窗口不超过曲长的四分之一——避免短曲里把正常前进误判成重开。
        val window = minOf(1_000L, sample.durationMs / 4)
        val restarted =
            sample.durationMs > 0L &&
                window > 0L &&
                previous.toLong() >= sample.durationMs - window &&
                reported <= window

        val jump = old == null || old.discontinuity != sample.discontinuity || restarted ||
            reported - predicted > 1000.0
        this.sample = sample
        end = nextEnd
        anchorTime = nowMillis
        anchorPosition = when {
            jump -> reported
            !sample.isPlaying -> maxOf(previous.toDouble(), reported).coerceAtMost(end.toDouble())
            else -> predicted
        }
        if (jump) previous = anchorPosition.toInt()
        error = if (sample.isPlaying) reported - anchorPosition else 0.0
        // Pay down jitter without stopping the sweep or visibly jumping it forward.
        val maxCorrectionPerMillis = speed.coerceAtLeast(0.01) * 0.12
        correctionMillis = maxOf(500.0, abs(error) / maxCorrectionPerMillis)
        return positionAt(nowMillis)
    }

    fun positionAt(nowMillis: Long): Int {
        previous = maxOf(previous, estimate(nowMillis).toInt()).coerceAtMost(end)
        return previous
    }

    private fun estimate(nowMillis: Long): Double {
        val current = sample ?: return anchorPosition
        if (!current.isPlaying) return anchorPosition
        val elapsed = (nowMillis - anchorTime).coerceAtLeast(0L)
        val correction = error * (elapsed / correctionMillis).coerceAtMost(1.0)
        return anchorPosition + elapsed * current.playbackSpeed.toDouble() + correction
    }
}
