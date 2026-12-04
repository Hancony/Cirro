package com.nevoit.cirro.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nevoit.cirro.R
import com.nevoit.material.core.component.Icon
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.component.VGap
import com.nevoit.material.core.interaction.AlphaIndication
import com.nevoit.material.theme.MaterialTheme

@Composable
internal fun ShelfSection(
    title: String,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
    content: @Composable () -> Unit = {},
) {
    Column(modifier) {
        VGap(36.dp)
        SectionTitle(title, onClick = onOpen)
        VGap(16.dp)
        content()
    }
}

@Composable
internal fun SectionTitle(
    text: String,
    horizontalPadding: Dp = 24.dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colors.content,
    chevronColor: Color = MaterialTheme.colors.contentVariant,
    fontWeight: FontWeight? = FontWeight.Medium,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.padding(horizontal = horizontalPadding).then(
            if (onClick == null) Modifier else Modifier.clickable(
                interactionSource = null,
                indication = AlphaIndication(),
                role = Role.Button,
                onClick = onClick,
            )
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.type.title4Emphasized,
            fontWeight = fontWeight,
            color = color,
            minLines = 1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onClick != null) {
            Icon(
                painter = painterResource(R.drawable.chevron_right_semibold),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = chevronColor,
            )
        }
    }
}
