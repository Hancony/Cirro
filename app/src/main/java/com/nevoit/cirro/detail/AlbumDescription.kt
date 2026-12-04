package com.nevoit.cirro.detail

import java.text.BreakIterator
import java.util.Locale

internal fun albumDescription(apple: String?, netease: String): String {
    // null means matching or the Chinese description request is still pending; empty means finished.
    if (apple == null) return ""
    if (!apple.isNullOrBlank()) {
        return apple.lineSequence().filter(String::isNotBlank).joinToString("\n\n")
    }
    val description = netease.trim()
    if (description.isEmpty()) return ""
    val sentences = BreakIterator.getSentenceInstance(Locale.CHINA)
    val text = description.replace(Regex("\\s+"), " ")
    sentences.setText(text)
    var start = sentences.first()
    var count = 0
    var end = sentences.next()
    while (end != BreakIterator.DONE) {
        if (text.substring(start, end).any(Char::isLetterOrDigit) && ++count > 1) return description
        start = end
        end = sentences.next()
    }
    return ""
}
