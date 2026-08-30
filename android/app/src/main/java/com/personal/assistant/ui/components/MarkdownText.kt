package com.personal.assistant.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.assistant.ui.theme.*

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = TextPrimary
) {
    val context = LocalContext.current
    val sections = parseMarkdownSections(markdown)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        sections.forEach { section ->
            when (section) {
                is MarkdownSection.CodeBlock -> {
                    CodeBlockCard(
                        code = section.code,
                        language = section.language,
                        onCopy = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Code", section.code))
                            Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
                is MarkdownSection.Header -> {
                    Text(
                        text = section.text,
                        style = when (section.level) {
                            1 -> MaterialTheme.typography.titleLarge
                            2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        },
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                is MarkdownSection.Paragraph -> {
                    val annotatedText = parseInlineFormatting(section.text, textColor)
                    Text(
                        text = annotatedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor,
                        lineHeight = 20.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    code: String,
    language: String,
    onCopy: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = HudCardFillLight)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = language.ifBlank { "code" }.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "Copy code",
                        tint = CyanPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .background(HudCardFillLight, RoundedCornerShape(4.dp))
                    .border(1.dp, CyanDim, RoundedCornerShape(4.dp))
                    .padding(8.dp)
            ) {
                Text(
                    text = code,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = CyanBright,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

private sealed class MarkdownSection {
    data class Header(val level: Int, val text: String) : MarkdownSection()
    data class CodeBlock(val language: String, val code: String) : MarkdownSection()
    data class Paragraph(val text: String) : MarkdownSection()
}

private fun parseMarkdownSections(markdown: String): List<MarkdownSection> {
    val sections = mutableListOf<MarkdownSection>()
    val lines = markdown.lines()
    var inCodeBlock = false
    var codeLanguage = ""
    val codeBuilder = StringBuilder()
    val textBuilder = StringBuilder()

    fun flushParagraph() {
        if (textBuilder.isNotBlank()) {
            sections.add(MarkdownSection.Paragraph(textBuilder.toString().trim()))
            textBuilder.clear()
        }
    }

    for (line in lines) {
        if (line.trim().startsWith("```")) {
            if (inCodeBlock) {
                // End code block
                sections.add(MarkdownSection.CodeBlock(codeLanguage, codeBuilder.toString().trimEnd()))
                codeBuilder.clear()
                codeLanguage = ""
                inCodeBlock = false
            } else {
                // Start code block
                flushParagraph()
                codeLanguage = line.trim().removePrefix("```").trim()
                inCodeBlock = true
            }
            continue
        }

        if (inCodeBlock) {
            codeBuilder.append(line).append("\n")
            continue
        }

        if (line.startsWith("# ")) {
            flushParagraph()
            sections.add(MarkdownSection.Header(1, line.removePrefix("# ").trim()))
        } else if (line.startsWith("## ")) {
            flushParagraph()
            sections.add(MarkdownSection.Header(2, line.removePrefix("## ").trim()))
        } else if (line.startsWith("### ")) {
            flushParagraph()
            sections.add(MarkdownSection.Header(3, line.removePrefix("### ").trim()))
        } else {
            if (line.isBlank() && textBuilder.isNotEmpty()) {
                flushParagraph()
            } else {
                if (textBuilder.isNotEmpty()) textBuilder.append("\n")
                textBuilder.append(line)
            }
        }
    }

    if (inCodeBlock) {
        sections.add(MarkdownSection.CodeBlock(codeLanguage, codeBuilder.toString().trimEnd()))
    } else {
        flushParagraph()
    }

    return sections.ifEmpty { listOf(MarkdownSection.Paragraph(markdown)) }
}

private fun parseInlineFormatting(text: String, defaultColor: Color): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        val len = text.length

        while (cursor < len) {
            // Bold & Italic: ***text***
            if (text.startsWith("***", cursor)) {
                val end = text.indexOf("***", cursor + 3)
                if (end != -1) {
                    val content = text.substring(cursor + 3, end)
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = defaultColor))
                    append(content)
                    pop()
                    cursor = end + 3
                    continue
                }
            }
            // Bold: **text**
            if (text.startsWith("**", cursor)) {
                val end = text.indexOf("**", cursor + 2)
                if (end != -1) {
                    val content = text.substring(cursor + 2, end)
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = defaultColor))
                    append(content)
                    pop()
                    cursor = end + 2
                    continue
                }
            }
            // Italic: *text*
            if (text.startsWith("*", cursor) && !text.startsWith("**", cursor)) {
                val end = text.indexOf("*", cursor + 1)
                if (end != -1) {
                    val content = text.substring(cursor + 1, end)
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = defaultColor))
                    append(content)
                    pop()
                    cursor = end + 1
                    continue
                }
            }
            // Inline code: `text`
            if (text.startsWith("`", cursor)) {
                val end = text.indexOf("`", cursor + 1)
                if (end != -1) {
                    val content = text.substring(cursor + 1, end)
                    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = HudCardFillLight, color = CyanBright))
                    append(" $content ")
                    pop()
                    cursor = end + 1
                    continue
                }
            }

            append(text[cursor])
            cursor++
        }
    }
}
