package com.example.designsystem

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import kotlinx.coroutines.delay

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "sealed", "data", "enum", "override",
    "suspend", "return", "if", "else", "when", "for", "while", "try", "catch", "finally",
    "import", "package", "private", "public", "internal", "protected", "true", "false", "null",
    "def", "async", "await", "from", "as", "with", "lambda", "yield", "pass", "raise",
    "const", "let", "function", "export", "default", "switch", "case", "break", "new",
    "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "CREATE", "TABLE", "AND", "OR"
)

fun highlightCodeSyntax(code: String): AnnotatedString {
    val lines = code.lines()
    return buildAnnotatedString {
        lines.forEachIndexed { lineIdx, line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("<!--")) {
                pushStyle(SpanStyle(color = Color(0xFF6E7F91)))
                append(line)
                pop()
            } else {
                var i = 0
                while (i < line.length) {
                    val ch = line[i]
                    when {
                        ch == '"' || ch == '\'' -> {
                            val quote = ch
                            val start = i
                            i++
                            while (i < line.length && (line[i] != quote || line[i - 1] == '\\')) {
                                i++
                            }
                            if (i < line.length) i++
                            pushStyle(SpanStyle(color = Color(0xFF7DD3FC)))
                            append(line.substring(start, i))
                            pop()
                        }
                        ch == '@' -> {
                            val start = i
                            i++
                            while (i < line.length && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                            pushStyle(SpanStyle(color = Color(0xFFF59E0B)))
                            append(line.substring(start, i))
                            pop()
                        }
                        ch.isDigit() -> {
                            val start = i
                            while (i < line.length && (line[i].isLetterOrDigit() || line[i] == '.' || line[i] == '_')) i++
                            pushStyle(SpanStyle(color = Color(0xFF34D399)))
                            append(line.substring(start, i))
                            pop()
                        }
                        ch.isLetter() || ch == '_' -> {
                            val start = i
                            while (i < line.length && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                            val word = line.substring(start, i)
                            when {
                                word in CODE_KEYWORDS -> {
                                    pushStyle(SpanStyle(color = Color(0xFF22D3EE), fontWeight = FontWeight.SemiBold))
                                    append(word)
                                    pop()
                                }
                                word.first().isUpperCase() -> {
                                    pushStyle(SpanStyle(color = Color(0xFF93C5FD)))
                                    append(word)
                                    pop()
                                }
                                else -> {
                                    pushStyle(SpanStyle(color = Color(0xFFE2E8F0)))
                                    append(word)
                                    pop()
                                }
                            }
                        }
                        else -> {
                            pushStyle(SpanStyle(color = Color(0xFF94A3B8)))
                            append(ch)
                            pop()
                            i++
                        }
                    }
                }
            }
            if (lineIdx < lines.lastIndex) append('\n')
        }
    }
}

@Composable
fun SyntaxHighlightedCodeBlock(
    code: String,
    language: String = "code",
    showLineNumbers: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    val highlighted = remember(code) { highlightCodeSyntax(code) }
    val lineCount = remember(code) { code.lines().size.coerceAtLeast(1) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.codeBackground)
            .border(BorderStroke(1.dp, tokens.glassBorder), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF121822))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = language.ifBlank { "code" }.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = tokens.accentCyan
            )
            IconButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
                    copied = true
                    Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .size(36.dp)
                    .testTag("copy_code_button")
            ) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = "Copy code",
                    tint = if (copied) MEndColors.EmeraldOk else MEndColors.MetallicSilver,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            if (showLineNumbers) {
                val nums = remember(lineCount) {
                    (1..lineCount).joinToString("\n")
                }
                Text(
                    text = nums,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFF475569)
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                text = highlighted,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}
