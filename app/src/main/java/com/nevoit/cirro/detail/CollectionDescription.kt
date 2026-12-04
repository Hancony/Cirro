package com.nevoit.cirro.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nevoit.cirro.R
import com.nevoit.cirro.data.UiSettingsStore
import com.nevoit.cirro.lyrics.data.decodeRichAppleAlbumDescription
import com.nevoit.cirro.ui.isListTopBlurSupported
import com.nevoit.cirro.ui.listTopBlur
import com.nevoit.kinetic.layout.indicator.ScrollIndicatorSpec
import com.nevoit.material.core.component.BottomSheet
import com.nevoit.material.core.component.ModalTopBar
import com.nevoit.material.core.component.ModalTopBarShade
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.core.layout.VerticalStack
import com.nevoit.material.core.modifier.BlurInputScale
import com.nevoit.material.core.modifier.progressiveTopBlur
import com.nevoit.material.core.utility.rememberColorProducer
import com.nevoit.material.theme.MaterialTheme
import org.koin.compose.koinInject

internal val LocalOpenDescriptionSheet =
    staticCompositionLocalOf<(String, String?) -> Unit> { { _, _ -> } }

@Composable
internal fun CollectionDescription(
    text: String,
    html: String?,
    background: ColorProducer,
    content: Color,
    contentVariant: ColorProducer,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
) {
    var overflowing by remember(text, maxLines) { mutableStateOf(false) }
    val openDescription = LocalOpenDescriptionSheet.current
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (overflowing) Modifier.clickable(
                    interactionSource = null,
                    indication = AlphaIndication(),
                    role = Role.Button,
                    onClickLabel = "展开简介",
                    onClick = { openDescription(text, html) },
                ) else Modifier
            )
            .testTag("collection-description"),
        content = {
            Text(
                text = text,
                style = MaterialTheme.type.subHeadline,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
                color = contentVariant(),
                maxLines = maxLines,
                overflow = TextOverflow.Clip,
                onTextLayout = { overflowing = it.didOverflowHeight },
                modifier = Modifier.fillMaxWidth(),
            )
            if (overflowing) {
                Text(
                    text = "更多",
                    style = MaterialTheme.type.subHeadline,
                    lineHeight = 20.sp,
                    letterSpacing = 0.1.sp,
                    color = content,
                    maxLines = 1,
                    modifier = Modifier
                        .drawWithCache {
                            val fadeEnd = 48.dp.toPx().coerceAtMost(size.width)
                            onDrawBehind {
                                val color = background()
                                drawRect(
                                    Brush.horizontalGradient(
                                        colors = listOf(color.copy(alpha = 0f), color),
                                        endX = fadeEnd,
                                    )
                                )
                            }
                        }
                        .padding(start = 48.dp)
                        .testTag("collection-description-more"),
                )
            }
        },
    ) { measurables, constraints ->
        val description = measurables.first().measure(constraints)
        val more = measurables.getOrNull(1)?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(description.width, description.height) {
            description.placeRelative(0, 0)
            more?.placeRelative(
                description.width - more.width,
                description[LastBaseline] - more[FirstBaseline],
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollectionDescriptionSheet(text: String, html: String?, onDismissed: () -> Unit) {
    val richText = remember(text, html) {
        html?.let(::decodeRichAppleAlbumDescription) ?: AnnotatedString(text)
    }
    val uiSettings = koinInject<UiSettingsStore>()
    val blurEnabled by uiSettings.listBlurEnabled.collectAsStateWithLifecycle()
    val useListBlur = blurEnabled && isListTopBlurSupported()
    val buttonBottom = 12.dp + 48.dp
    val contentTop = buttonBottom + 12.dp
    val bottomPadding = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues()
        .calculateBottomPadding() + 24.dp
    BottomSheet(onDismissed = onDismissed) { slideOut ->
        VerticalStack(
            modifier = Modifier
                .fillMaxSize()
                .listTopBlur(
                    height = contentTop + 12.dp,
                    radius = 16.dp,
                    background = rememberColorProducer(MaterialTheme.colors.elevatedPageBackground),
                    enabled = useListBlur,
                )
                .progressiveTopBlur(
                    height = contentTop,
                    inputScale = BlurInputScale.Fixed(1 / 3f),
                    enabled = blurEnabled && !useListBlur,
                    radius = 16.dp,
                )
                .testTag("collection-description-sheet"),
            contentPadding = PaddingValues(top = contentTop, bottom = bottomPadding),
            scrollIndicator = ScrollIndicatorSpec(
                startPadding = contentTop,
                endPadding = bottomPadding,
            ),
        ) {
            item(key = "description") {
                Text(
                    text = richText,
                    style = MaterialTheme.type.body.copy(lineHeight = 22.sp),
                    color = MaterialTheme.colors.content,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                )
            }
        }
        ModalTopBarShade(visible = true)
        ModalTopBar(
            leading = {
                Action(
                    iconRes = R.drawable.chevron_left_nav,
                    label = "返回",
                    onClick = slideOut,
                )
            },
            modifier = Modifier.padding(12.dp),
        )
    }
}
