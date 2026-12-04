package com.nevoit.cirro.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nevoit.cirro.R
import com.nevoit.material.core.component.CircleIconButton
import com.nevoit.material.theme.MaterialTheme

@Composable
internal fun BoxScope.PageBackButton(
    onBack: () -> Unit,
    label: String = "返回",
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .align(Alignment.TopStart)
            .statusBarsPadding()
            .padding(12.dp)
    ) {
        CircleIconButton(
            iconRes = R.drawable.chevron_left_nav,
            label = label,
            background = MaterialTheme.colors.iconButtonBackground,
            tint = MaterialTheme.colors.onIconButton,
            onClick = onBack,
        )
    }
}
