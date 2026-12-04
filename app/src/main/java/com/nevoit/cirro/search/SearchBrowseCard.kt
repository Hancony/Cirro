package com.nevoit.cirro.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import com.nevoit.cirro.ui.rememberSearchBrowseCoverRequest
import com.nevoit.material.clip.cornerMaskClip
import com.nevoit.material.core.component.Text
import com.nevoit.material.navigation.NavigationCaller
import com.nevoit.material.navigation.navigationCaller
import com.nevoit.material.navigation.rememberNavigationCaller
import com.nevoit.material.theme.MaterialTheme

@Composable
internal fun SearchBrowseCard(
    title: String,
    cover: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    callerKey: Any? = null,
    onClickFromCaller: ((NavigationCaller) -> Unit)? = null,
) {
    val shape = remember { RoundedRectangle(16.dp) }
    val caller = if (onClickFromCaller != null) {
        rememberNavigationCaller(
            shape = shape,
            backgroundColor = Color.Transparent,
            key = checkNotNull(callerKey),
        )
    } else null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(2f)
            .then(if (caller != null) Modifier.navigationCaller(caller) else Modifier.cornerMaskClip(shape))
            .then(
                if (onClick != null || onClickFromCaller != null) Modifier.clickable(role = Role.Button) {
                    if (caller != null && onClickFromCaller != null) onClickFromCaller(caller)
                    else onClick?.invoke()
                } else Modifier
            ),
    ) {
        AsyncImage(
            model = rememberSearchBrowseCoverRequest(cover),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Text(
            text = title,
            color = Color.White,
            style = MaterialTheme.type.subHeadlineEmphasized,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
        )
    }
}
