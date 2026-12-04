package com.nevoit.cirro.benchmark

import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nevoit.cirro.ui.ListBlurAlgorithm
import com.nevoit.cirro.ui.isListTopBlurSupported
import com.nevoit.cirro.ui.listTopBlur
import com.nevoit.material.core.modifier.BlurInputScale
import com.nevoit.material.core.modifier.progressiveTopBlur
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.delay

class ListBlurBenchmarkActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(isListTopBlurSupported()) { "List blur comparison requires Android 13 or later" }
        enableEdgeToEdge()
        val variant = BlurVariant.valueOf(intent.getStringExtra("algorithm") ?: BlurVariant.QuartzCore.name)
        val radius = intent.getIntExtra("radiusDp", 8).coerceIn(4, 32).dp
        val minRadius = intent.getFloatExtra("minRadiusDp", 1f)
            .takeIf { it.isFinite() }?.coerceIn(0f, radius.value)?.dp ?: 1.dp
        val scrollPreview = intent.getBooleanExtra("scrollPreview", false)
        var scaleRequest by mutableIntStateOf(0)
        val control = Button(this).apply {
            text = "Scale"
            isAllCaps = false
            setOnClickListener { scaleRequest++ }
        }
        val list = ComposeView(this).apply {
            setContent {
                BenchmarkList(variant, radius, minRadius, scrollPreview, scaleRequest) { scaling ->
                    control.text = if (scaling) "Scaling" else "Scale"
                    control.isEnabled = !scaling
                }
            }
        }
        setContentView(FrameLayout(this).apply {
            addView(list, FrameLayout.LayoutParams(-1, -1))
            addView(control, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        })
        ViewCompat.setOnApplyWindowInsetsListener(control) { view, insets ->
            val params = view.layoutParams as FrameLayout.LayoutParams
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            if (params.bottomMargin != bottom) {
                params.bottomMargin = bottom
                view.layoutParams = params
            }
            insets
        }
    }
}

private enum class BlurVariant { QuartzCore, HyperOS, HyperOSLowRes, HyperOSPrefiltered, Haze }

private val PageBackground = Color(0xff14161a)
private val StripHeight = 112.dp
private val PageBackgroundColor = ColorProducer { PageBackground }

@Composable
private fun BenchmarkList(
    variant: BlurVariant,
    radius: Dp,
    minRadius: Dp,
    scrollPreview: Boolean,
    scaleRequest: Int,
    onScaling: (Boolean) -> Unit,
) {
    val scale = remember { Animatable(1f) }
    var scaling by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    if (scrollPreview) {
        val distance = with(LocalDensity.current) { 544.dp.toPx() }
        LaunchedEffect(listState, distance) {
            delay(1800)
            listState.animateScrollBy(distance, tween(3200, easing = LinearEasing))
        }
    }
    LaunchedEffect(scaleRequest) {
        if (scaleRequest == 0) return@LaunchedEffect
        scaling = true
        onScaling(true)
        try {
            repeat(3) {
                scale.animateTo(.92f, tween(350))
                scale.animateTo(1f, tween(350))
            }
        } finally {
            scaling = false
            onScaling(false)
        }
    }
    val blur = remember(variant, radius, minRadius) {
        when (variant) {
            BlurVariant.QuartzCore -> Modifier.listTopBlur(
                StripHeight, radius, PageBackgroundColor,
                algorithm = ListBlurAlgorithm.QuartzCore,
                failOnShaderError = true,
            )
            BlurVariant.HyperOS -> Modifier.listTopBlur(
                StripHeight, radius, PageBackgroundColor,
                algorithm = ListBlurAlgorithm.HyperOS,
                failOnShaderError = true,
            )
            BlurVariant.HyperOSLowRes, BlurVariant.HyperOSPrefiltered -> Modifier.listTopBlur(
                StripHeight, radius, PageBackgroundColor,
                algorithm = if (variant == BlurVariant.HyperOSPrefiltered) {
                    ListBlurAlgorithm.HyperOSPrefiltered
                } else {
                    ListBlurAlgorithm.HyperOSLowRes
                },
                failOnShaderError = true,
                lowResolutionMinRadius = minRadius,
                prefilterAtHalfResolution = false,
            )
            BlurVariant.Haze -> Modifier.progressiveTopBlur(
                height = StripHeight,
                radius = radius,
                inputScale = BlurInputScale.Fixed(1 / 3f),
            )
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    compositingStrategy = if (scaling) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .background(PageBackground),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().then(blur),
                state = listState,
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                items(240, key = { it }) { index -> BenchmarkRow(index) }
            }
            Box(
                Modifier.fillMaxWidth().height(StripHeight + 24.dp).background(
                    Brush.verticalGradient(listOf(PageBackground.copy(alpha = .55f), Color.Transparent)),
                ),
            )
        }
    }
}

@Composable
private fun BenchmarkRow(index: Int) {
    val artwork = remember(index) {
        val hue = (index * 37 % 360).toFloat()
        Brush.linearGradient(listOf(Color.hsv(hue, .75f, .95f), Color.hsv((hue + 90f) % 360f, .85f, .48f)))
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(52.dp).background(artwork))
        Column {
            BasicText("Track ${index + 1}", style = TextStyle(color = Color.White, fontSize = 17.sp))
            BasicText("Artist · Album ${index % 12 + 1}", style = TextStyle(color = Color.LightGray, fontSize = 13.sp))
        }
    }
}
