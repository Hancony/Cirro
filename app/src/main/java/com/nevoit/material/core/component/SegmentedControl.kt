package com.nevoit.material.core.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Springs
import kotlin.math.roundToInt

@Composable
fun SegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    require(selectedIndex in labels.indices)
    val colors = MaterialTheme.colors
    val haptic = LocalHapticFeedback.current
    val segmentSpacing = 4.dp
    val indicatorIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = Springs.smooth(
            durationMillis = 250,
            extraBounce = 0.1,
            visibilityThreshold = 0.0001f,
        ),
        label = "segmentIndicator",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(Capsule())
            .background(colors.segmentedControlBackground)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val spacing = segmentSpacing.roundToPx()
                    val width = ((constraints.maxWidth - spacing * labels.lastIndex) / labels.size)
                        .coerceAtLeast(0)
                    val indicator = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        indicator.placeRelative(((width + spacing) * indicatorIndex).roundToInt(), 0)
                    }
                }
                .clip(Capsule())
                .background(colors.segmentedControlIndicator),
        )
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(segmentSpacing)) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(Capsule())
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            interactionSource = null,
                            indication = null,
                            role = Role.Tab,
                            onClick = {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onSelectedIndexChange(index)
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.type.subHeadlineEmphasized,
                        color = if (selected) colors.onSegmentedControlIndicator
                            else colors.onSegmentedControlBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
