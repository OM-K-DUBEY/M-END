package com.example.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGlassTokens

private sealed interface MarkdownSegment {
    data class TextBlock(val text: String) : MarkdownSegment
    data class CodeBlock(val language: String, val code: String) : MarkdownSegment
}

private fun splitMarkdownSegments(markdown: String): List<MarkdownSegment> {
    val segments = mutableListOf<MarkdownSegment>()
    val lines = markdown.lines()
    val textBuffer = StringBuilder()
    var inCode = false
    var codeLang = ""
    val codeBuffer = StringBuilder()

    for (line in lines) {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            if (!inCode) {
                if (textBuffer.isNotBlank()) {
                    segments += MarkdownSegment.TextBlock(textBuffer.toString().trimEnd())
                    textBuffer.clear()
                }
                inCode = true
                codeLang = trimmed.removePrefix("```").trim()
                codeBuffer.clear()
            } else {
                segments += MarkdownSegment.CodeBlock(codeLang, codeBuffer.toString().trimEnd())
                inCode = false
                codeLang = ""
            }
        } else if (inCode) {
            if (codeBuffer.isNotEmpty()) codeBuffer.append('\n')
            codeBuffer.append(line)
        } else {
            if (textBuffer.isNotEmpty()) textBuffer.append('\n')
            textBuffer.append(line)
        }
    }

    if (inCode && codeBuffer.isNotEmpty()) {
        segments += MarkdownSegment.CodeBlock(codeLang, codeBuffer.toString())
    } else if (textBuffer.isNotBlank()) {
        segments += MarkdownSegment.TextBlock(textBuffer.toString().trimEnd())
    }
    return segments
}

private fun formatInlineMarkdown(raw: String, codeBg: Color, codeColor: Color): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < raw.length) {
            when {
                raw.startsWith("**", i) -> {
                    val end = raw.indexOf("**", i + 2)
                    if (end != -1) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(raw.substring(i + 2, end))
                        pop()
                        i = end + 2
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                raw[i] == '`' -> {
                    val end = raw.indexOf('`', i + 1)
                    if (end != -1) {
                        pushStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                background = codeBg,
                                color = codeColor
                            )
                        )
                        append(" ${raw.substring(i + 1, end)} ")
                        pop()
                        i = end + 1
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                raw[i] == '*' && (i + 1 < raw.length && raw[i + 1] != ' ') -> {
                    val end = raw.indexOf('*', i + 1)
                    if (end != -1) {
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        append(raw.substring(i + 1, end))
                        pop()
                        i = end + 1
                    } else {
                        append(raw[i])
                        i++
                    }
                }
                else -> {
                    append(raw[i])
                    i++
                }
            }
        }
    }
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val segments = remember(markdown) { splitMarkdownSegments(markdown) }
    val inlineCodeBg = tokens.accentCyan.copy(alpha = 0.14f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        segments.forEach { segment ->
            when (segment) {
                is MarkdownSegment.CodeBlock -> {
                    SyntaxHighlightedCodeBlock(
                        code = segment.code,
                        language = segment.language
                    )
                }
                is MarkdownSegment.TextBlock -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        segment.text.lines().forEach { line ->
                            val trimmed = line.trim()
                            when {
                                trimmed.startsWith("### ") -> {
                                    Text(
                                        text = formatInlineMarkdown(trimmed.removePrefix("### "), inlineCodeBg, tokens.accentCyan),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.accentIce
                                    )
                                }
                                trimmed.startsWith("## ") -> {
                                    Text(
                                        text = formatInlineMarkdown(trimmed.removePrefix("## "), inlineCodeBg, tokens.accentCyan),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                trimmed.startsWith("# ") -> {
                                    Text(
                                        text = formatInlineMarkdown(trimmed.removePrefix("# "), inlineCodeBg, tokens.accentCyan),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                trimmed.startsWith("> ") -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(tokens.glassSurface.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(18.dp)
                                                .background(tokens.accentCyan, RoundedCornerShape(2.dp))
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = formatInlineMarkdown(trimmed.removePrefix("> "), inlineCodeBg, tokens.accentCyan),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                                    Row(modifier = Modifier.padding(start = 6.dp)) {
                                        Text(
                                            text = "•",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = tokens.accentCyan
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = formatInlineMarkdown(trimmed.drop(2), inlineCodeBg, tokens.accentCyan),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                trimmed.isNotEmpty() -> {
                                    Text(
                                        text = formatInlineMarkdown(trimmed, inlineCodeBg, tokens.accentCyan),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
