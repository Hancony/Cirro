package com.nevoit.cirro.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.theme.MaterialTheme

@Composable
internal fun StatusText(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.type.footnote, color = MaterialTheme.colors.contentVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp)
    )
}

@Composable
internal fun LoadingMore(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        ProgressView(
            modifier = Modifier
                .progressSemantics()
                .padding(vertical = 24.dp)
                .size(24.dp),
            color = MaterialTheme.colors.content.copy(.5f),
        )
    }
}

@Composable
internal fun LoadFailure(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
        .padding(horizontal = 24.dp),
    color: Color = MaterialTheme.colors.contentVariant,
    retryColor: Color = MaterialTheme.colors.primary,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            "加载失败。",
            style = MaterialTheme.type.subHeadline,
            color = color,
            maxLines = 1,
            softWrap = false
        )
        Text(
            "重试",
            style = MaterialTheme.type.subHeadlineEmphasized,
            color = retryColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .clickable(
                    interactionSource = null,
                    indication = AlphaIndication(),
                    role = Role.Button,
                    onClick = onRetry,
                )
                .padding(vertical = 24.dp),
        )
    }
}
