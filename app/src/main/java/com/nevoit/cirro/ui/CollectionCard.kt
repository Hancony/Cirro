package com.nevoit.cirro.ui

import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.palette.CoverPalette
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.modifier.thenIf
import com.nevoit.material.navigation.NavigationCaller
import com.nevoit.material.navigation.navigationCaller
import com.nevoit.material.navigation.rememberNavigationCaller
import com.nevoit.material.theme.MaterialTheme
import org.koin.compose.koinInject

@Composable
internal fun CollectionCard(
    title: String,
    subtitle: String?,
    model: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    indication: Indication? = LocalIndication.current,
    contentColor: Color = MaterialTheme.colors.content,
    subtitleColor: Color = MaterialTheme.colors.contentVariant,
    coverBackground: Color = Color.Transparent,
    onError: ((AsyncImagePainter.State.Error) -> Unit)? = null,
    callerKey: Any? = null,
    onClickFromCaller: ((NavigationCaller) -> Unit)? = null,
    explicit: Boolean = false,
    coverOverlay: @Composable BoxScope.() -> Unit = {},
) {
    val palette = koinInject<CoverPalette>()
    val cover = (if (model is ImageRequest) model.data else model) as? String
    LaunchedEffect(palette, cover) { cover?.let(palette::prefetch) }
    val interactionSource = remember { MutableInteractionSource() }
    val caller = if (onClickFromCaller != null) {
        rememberNavigationCaller(
            shape = remember { RoundedRectangle(12.dp) },
            backgroundColor = Color.Transparent,
            key = checkNotNull(callerKey),
        )
    } else null
    Column(
        modifier
            .clickable(interactionSource = interactionSource, indication = null) {
                if (caller != null && onClickFromCaller != null) onClickFromCaller(caller)
                else onClick()
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(if (caller != null) Modifier.navigationCaller(caller) else Modifier)
                .clip(RoundedRectangle(12.dp))
                // 透明就别挂 background：多一层纯透明的填充，封面又是整块不透明的，
                // 白让 GPU 多画一遍。只有真要垫底色（占位）时才加这层。
                .thenIf(coverBackground != Color.Transparent) { background(coverBackground) }
                .indication(interactionSource, indication),
        ) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = onError,
                modifier = Modifier.matchParentSize(),
            )
            coverOverlay()
        }
        VGap(8.dp)
        ExplicitText(
            title, explicit = explicit, explicitColor = subtitleColor,
            style = MaterialTheme.type.subHeadline, color = contentColor,
            minLines = 1, maxLines = 1,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (subtitle != null) {
            Text(
                subtitle, style = MaterialTheme.type.footnote, color = subtitleColor,
                minLines = 1, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
