package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAvrestColors
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.VazirmatnFamily
import com.example.ui.theme.containsRtlScript

private sealed interface MarkdownBlock {
    data class TextParagraph(val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
}

@Composable
fun MarkdownMessageText(
    markdown: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val palette = LocalAvrestColors.current

    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is MarkdownBlock.CodeBlock -> {
                        CodeBlockCard(
                            language = block.language,
                            code = block.code,
                        )
                    }

                    is MarkdownBlock.TextParagraph -> {
                        val lines = block.text.lines()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            lines.forEach { line ->
                                if (line.isBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                } else {
                                    val isRtlLine = containsRtlScript(line)
                                    val lineFont = if (isRtlLine) VazirmatnFamily else PlusJakartaSansFamily
                                    val textDir = if (isRtlLine) TextDirection.Rtl else TextDirection.Ltr
                                    val trimmed = line.trimStart()

                                    when {
                                        trimmed.startsWith("### ") -> {
                                            Text(
                                                text = formatInlineMarkdown(trimmed.removePrefix("### "), palette.cyanGlow),
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontFamily = lineFont,
                                                    fontWeight = FontWeight.Bold,
                                                    textDirection = textDir,
                                                ),
                                                color = textColor,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }

                                        trimmed.startsWith("## ") || trimmed.startsWith("# ") -> {
                                            val clean = trimmed.removePrefix("## ").removePrefix("# ")
                                            Text(
                                                text = formatInlineMarkdown(clean, palette.cyanGlow),
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontFamily = lineFont,
                                                    fontWeight = FontWeight.Bold,
                                                    textDirection = textDir,
                                                ),
                                                color = textColor,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }

                                        trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                                            val bulletBody = trimmed.drop(2)
                                            CompositionLocalProvider(
                                                LocalLayoutDirection provides if (isRtlLine) LayoutDirection.Rtl else LayoutDirection.Ltr
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.Top,
                                                ) {
                                                    Text(
                                                        text = "•",
                                                        color = palette.neonPurple,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 16.sp,
                                                        modifier = Modifier.padding(top = 1.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = formatInlineMarkdown(bulletBody, palette.cyanGlow),
                                                        style = MaterialTheme.typography.bodyLarge.copy(
                                                            fontFamily = lineFont,
                                                            textDirection = textDir,
                                                        ),
                                                        color = textColor,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }

                                        else -> {
                                            Text(
                                                text = formatInlineMarkdown(line, palette.cyanGlow),
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    fontFamily = lineFont,
                                                    textDirection = textDir,
                                                ),
                                                color = textColor,
                                                modifier = Modifier.fillMaxWidth(),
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
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
) {
    val palette = LocalAvrestColors.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF05050A))
                .border(1.dp, palette.borderSubtle, RoundedCornerShape(14.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surfaceElevated)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = language.ifBlank { "code" },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFamily,
                    ),
                    color = palette.cyanGlow,
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy code",
                        tint = if (copied) palette.successColor else palette.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = JetBrainsMonoFamily,
                        lineHeight = 20.sp,
                    ),
                    color = Color(0xFFE2E8F0),
                )
            }
        }
    }
}

private fun parseMarkdownBlocks(input: String): List<MarkdownBlock> {
    val result = mutableListOf<MarkdownBlock>()
    val lines = input.lines()
    val textBuffer = StringBuilder()
    var inCode = false
    var codeLang = ""
    val codeBuffer = StringBuilder()

    for (line in lines) {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            if (!inCode) {
                if (textBuffer.isNotEmpty()) {
                    result.add(MarkdownBlock.TextParagraph(textBuffer.toString().trimEnd()))
                    textBuffer.clear()
                }
                inCode = true
                codeLang = trimmed.removePrefix("```").trim()
                codeBuffer.clear()
            } else {
                result.add(MarkdownBlock.CodeBlock(codeLang, codeBuffer.toString().trimEnd()))
                inCode = false
                codeLang = ""
            }
        } else if (inCode) {
            codeBuffer.appendLine(line)
        } else {
            textBuffer.appendLine(line)
        }
    }

    if (inCode) {
        result.add(MarkdownBlock.CodeBlock(codeLang, codeBuffer.toString().trimEnd()))
    } else if (textBuffer.isNotEmpty()) {
        result.add(MarkdownBlock.TextParagraph(textBuffer.toString().trimEnd()))
    }
    return result
}

private fun formatInlineMarkdown(text: String, codeAccent: Color): AnnotatedString =
    buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }

                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end != -1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFamily,
                                color = codeAccent,
                                background = Color(0x331E293B),
                            )
                        ) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append('`')
                        i++
                    }
                }

                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
