package com.nevoit.cirro.macrobenchmark

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListBlurBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val arguments = InstrumentationRegistry.getArguments()
    private val targetPackage = requireNotNull(arguments.getString("targetPackage"))
    private val iterations = (arguments.getString("iterations") ?: "10").toInt().also { require(it >= 1) }
    private val radius = (arguments.getString("radiusDp") ?: "8").toInt().also { require(it in 4..32) }

    @Test fun quartzCoreScroll() = compare("QuartzCore", action = { scroll() })
    @Test fun hyperOsScroll() = compare("HyperOS", action = { scroll() })
    @Test fun hyperOsLowResScroll() = compare("HyperOSLowRes", action = { scroll() })
    @Test fun hyperOsPrefilteredScroll() = compare("HyperOSPrefiltered", action = { scroll() })
    @Test fun hazeScroll() = compare("Haze", action = { scroll() })
    @Test fun quartzCoreScale() = compare("QuartzCore", action = { scale() })
    @Test fun hyperOsScale() = compare("HyperOS", action = { scale() })
    @Test fun hyperOsLowResScale() = compare("HyperOSLowRes", action = { scale() })
    @Test fun hyperOsPrefilteredScale() = compare("HyperOSPrefiltered", action = { scale() })
    @Test fun hazeScale() = compare("Haze", action = { scale() })

    private fun compare(algorithm: String, action: MacrobenchmarkScope.() -> Unit) {
        assumeTrue("Requires API 34+ to preserve the installed app during compilation reset", Build.VERSION.SDK_INT >= 34)
        rule.measureRepeated(
            packageName = targetPackage,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(
                baselineProfileMode = BaselineProfileMode.Disable,
                warmupIterations = 3,
            ),
            startupMode = StartupMode.WARM,
            iterations = iterations,
            setupBlock = {
                startActivityAndWait(Intent(Intent.ACTION_MAIN).apply {
                    component = ComponentName(targetPackage, "com.nevoit.cirro.benchmark.ListBlurBenchmarkActivity")
                    putExtra("algorithm", algorithm)
                    putExtra("radiusDp", radius)
                })
                check(device.wait(Until.hasObject(By.pkg(targetPackage).text("Scale")), 10_000)) {
                    "The list blur benchmark activity did not show its Scale control"
                }
                SystemClock.sleep(400)
            },
            measureBlock = action,
        )
    }

    private fun MacrobenchmarkScope.scroll() {
        val x = device.displayWidth / 2
        val start = device.displayHeight * 7 / 10
        val end = device.displayHeight * 3 / 10
        repeat(6) {
            check(device.swipe(x, start, x, end, 36))
            SystemClock.sleep(150)
        }
        SystemClock.sleep(350)
    }

    private fun MacrobenchmarkScope.scale() {
        val button = checkNotNull(device.findObject(By.pkg(targetPackage).text("Scale")))
        button.click()
        check(device.wait(Until.hasObject(By.pkg(targetPackage).text("Scaling")), 2_000))
        check(device.wait(Until.hasObject(By.pkg(targetPackage).text("Scale")), 8_000))
    }
}
