package com.nevoit.cirro.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nevoit.material.core.modifier.thenIf
import com.nevoit.material.theme.MaterialTheme

@Composable
internal fun CoverImage(
    cover: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    AsyncImage(
        model = remember(context, cover) {
            ImageRequest.Builder(context)
                .data(cover.takeIf { it.isNotBlank() })
                .crossfade(true)
                .build()
        },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.thenIf(cover.isBlank()) {
            background(MaterialTheme.colors.cardBackground)
        },
    )
}
