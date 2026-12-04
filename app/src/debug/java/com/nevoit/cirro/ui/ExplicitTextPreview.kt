package com.nevoit.cirro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nevoit.material.core.component.Text
import com.nevoit.material.core.modifier.marquee
import com.nevoit.material.theme.MaterialTheme

@Preview(name = "E 标 · 浅色", showBackground = true, widthDp = 320)
@Preview(name = "E 标 · 大字体", showBackground = true, widthDp = 320, fontScale = 1.6f)
@Composable
private fun ExplicitTextPreview() {
    ExplicitTextSamples(darkTheme = false)
}

@Preview(name = "E 标 · 深色", showBackground = true, widthDp = 320)
@Composable
private fun ExplicitTextDarkPreview() {
    ExplicitTextSamples(darkTheme = true)
}

@Composable
private fun ExplicitTextSamples(darkTheme: Boolean) {
    MaterialTheme(darkTheme = darkTheme) {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colors.background)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Sample("短歌名", "FE!N", maxLines = 1)
            Sample("单行截断", "这是一首名字很长很长的歌 / A Very Long Song Title", maxLines = 1)
            Sample("两行截断", "这是一张名字很长的专辑，最后一行也要保留标记 / The Extended Album Edition", maxLines = 2)
            Sample("自然换行", "Short first line\n最后一行", maxLines = 3)
            Sample("Emoji 与组合字符", "👨‍👩‍👧‍👦 Cafe\u0301 🎵 ".repeat(8), maxLines = 2)
            Sample("从右向左", "أغنية طويلة جدًا لاختبار موضع العلامة في نهاية العنوان", maxLines = 2)
            Text("跑马灯 · E 随文字滚动", style = MaterialTheme.type.footnote, color = MaterialTheme.colors.contentVariant)
            ExplicitText(
                text = "A Long Song Title Scrolls Together With Its Explicit Badge",
                explicit = true,
                explicitColor = MaterialTheme.colors.contentVariant,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().marquee(),
            )
            Text("居中标题", style = MaterialTheme.type.footnote, color = MaterialTheme.colors.contentVariant)
            ExplicitText(
                text = "A Long Album Title That Will Be Truncated",
                explicit = true,
                maxLines = 2,
                textAlign = TextAlign.Center,
                style = MaterialTheme.type.title2,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("极窄空间", style = MaterialTheme.type.footnote, color = MaterialTheme.colors.contentVariant)
            ExplicitText("Long title", explicit = true, maxLines = 1, modifier = Modifier.width(10.dp))
            Text("无 E 标", style = MaterialTheme.type.footnote, color = MaterialTheme.colors.contentVariant)
            ExplicitText("普通标题保持原有 Text 排版", explicit = false, maxLines = 1)
        }
    }
}

@Composable
private fun Sample(label: String, title: String, maxLines: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.type.footnote, color = MaterialTheme.colors.contentVariant)
        ExplicitText(title, explicit = true, maxLines = maxLines, style = MaterialTheme.type.body)
    }
}

@Preview(name = "专辑卡片 · 单词中间截断", showBackground = true, widthDp = 152)
@Composable
private fun ExplicitAlbumCardTitlePreview() {
    MaterialTheme(darkTheme = false) {
        ExplicitText(
            text = "Red Wine Supernova - Single",
            explicit = true,
            explicitColor = MaterialTheme.colors.contentVariant,
            style = MaterialTheme.type.subHeadline,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Preview(name = "专辑头部 · 完整居中标题", showBackground = true, widthDp = 312)
@Composable
private fun ExplicitAlbumHeaderTitlePreview() {
    MaterialTheme(darkTheme = false) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            ExplicitText(
                text = "SAWAYAMA",
                explicit = true,
                style = MaterialTheme.type.title4Emphasized,
                lineHeight = 26.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}
