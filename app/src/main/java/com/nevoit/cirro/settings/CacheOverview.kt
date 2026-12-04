package com.nevoit.cirro.settings

import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.materialkolor.blend.Blend
import com.nevoit.cirro.R
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.component.Text
import com.nevoit.material.theme.MaterialTheme
import com.nevoit.material.theme.tokens.Amber400
import com.nevoit.material.theme.tokens.Emerald400

@Composable
internal fun CacheOverview(usage: CacheUsage?) {
    val colors = MaterialTheme.colors
    val context = LocalContext.current
    val categoryColors = remember(colors.primary) {
        mapOf(
            CacheCategory.Audio to colors.primary,
            CacheCategory.Images to Color(
                Blend.harmonize(
                    Amber400.toArgb(),
                    colors.primary.toArgb()
                )
            ),
            CacheCategory.Lyrics to Color(
                Blend.harmonize(
                    Emerald400.toArgb(),
                    colors.primary.toArgb()
                )
            ),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        CacheCategory.entries.forEach { category ->
            CacheInfoRow(
                label = category.title,
                value = usage?.get(category)?.let { Formatter.formatShortFileSize(context, it) }
                    ?: "—",
                iconRes = category.iconRes,
            )
        }
        CacheInfoRow(
            label = "总计",
            value = usage?.let { Formatter.formatShortFileSize(context, it.total) } ?: "—",
            iconRes = R.drawable.external_drive,
            total = true,
        )
    }
}

@Composable
private fun CacheInfoRow(
    label: String,
    value: String,
    @DrawableRes iconRes: Int,
    total: Boolean = false
) {
    val content = MaterialTheme.colors.content
    val labelColor = content.copy(alpha = if (total) 1f else 0.5f)
    Row(
        Modifier
            .fillMaxWidth()
            .height(32.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = null,
            tint = labelColor,
            modifier = Modifier
                .size(24.dp)
                .padding(2.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.type.body,
            fontSize = 16.sp,
            lineHeight = 16.sp,
            color = labelColor,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.type.body,
            fontSize = 16.sp,
            lineHeight = 16.sp,
            color = content,
            textAlign = TextAlign.End,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .weight(1f),
        )
    }
}

private val CacheCategory.iconRes: Int
    @DrawableRes get() = when (this) {
        CacheCategory.Audio -> R.drawable.music_notes
        CacheCategory.Images -> R.drawable.photo
        CacheCategory.Lyrics -> R.drawable.lyrics
    }
