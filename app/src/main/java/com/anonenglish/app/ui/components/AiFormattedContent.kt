package com.anonenglish.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonenglish.app.ui.theme.AccentColor
import com.anonenglish.app.ui.theme.CardSubtle
import com.anonenglish.app.ui.theme.Line
import com.anonenglish.app.ui.theme.Muted
import com.anonenglish.app.ui.theme.SoftAccent

internal sealed interface AiBlock {
    data class SectionHeader(val title: String) : AiBlock
    data class Bullet(val marker: String, val text: String) : AiBlock
    data class Quote(val text: String) : AiBlock
    data class Paragraph(val text: String) : AiBlock
    data object Divider : AiBlock
}

internal data class AiSection(
    val title: String?,
    val blocks: List<AiBlock>
)

private val thinkBlockRegex = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
private val unclosedThinkRegex = Regex("^\\s*<think>[\\s\\S]*$", RegexOption.IGNORE_CASE)
private val outerFenceRegex = Regex("^```(?:markdown|md|text)?\\s*\\n([\\s\\S]*?)\\n```\\s*$", RegexOption.IGNORE_CASE)
private val bracketHeaderRegex = Regex("^【([^】]{1,24})】[：:\\s]*(.*)$")
private val mdHeadingRegex = Regex("^#{1,6}\\s+(.+?)(?:\\s*#+)?$")
private val boldOnlyHeaderRegex = Regex("^\\*{2}([^*]{1,24})\\*{2}[：:]?\\s*(.*)$")
private val unorderedBulletRegex = Regex("^[-*•·]\\s+(.+)$")
private val orderedBulletRegex = Regex("^(\\d{1,2}[.、)]|[①②③④⑤⑥⑦⑧⑨⑩])\\s*(.+)$")
private val dividerRegex = Regex("^([-*_])\\1{2,}$")
private val inlineTokenRegex = Regex(
    "(\\*\\*(.+?)\\*\\*|__(.+?)__|`([^`]+)`|\\[([^\\]]+)]\\([^)]+\\)|(?<!\\*)\\*([^*\\n]+)\\*(?!\\*))"
)

internal fun sanitizeAiMarkdown(raw: String): String {
    var cleaned = raw.replace("\r\n", "\n").replace('\r', '\n')
    cleaned = thinkBlockRegex.replace(cleaned, "")
    if (unclosedThinkRegex.matches(cleaned)) cleaned = ""
    cleaned = cleaned.trim()
    outerFenceRegex.matchEntire(cleaned)?.let { cleaned = it.groupValues[1].trim() }
    return cleaned
}

internal fun parseAiBlocks(raw: String): List<AiBlock> {
    val cleaned = sanitizeAiMarkdown(raw)
    if (cleaned.isBlank()) return emptyList()
    val blocks = mutableListOf<AiBlock>()
    val paragraphLines = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphLines.isNotEmpty()) {
            blocks += AiBlock.Paragraph(paragraphLines.joinToString("\n"))
            paragraphLines.clear()
        }
    }

    for (rawLine in cleaned.lines()) {
        val line = rawLine.trim()
        if (line.isEmpty()) {
            flushParagraph()
            continue
        }
        if (line.startsWith("```")) {
            flushParagraph()
            continue
        }
        if (dividerRegex.matches(line)) {
            flushParagraph()
            if (blocks.lastOrNull() != AiBlock.Divider) blocks += AiBlock.Divider
            continue
        }
        val mdMatch = mdHeadingRegex.matchEntire(line)
        if (mdMatch != null) {
            flushParagraph()
            val title = stripInlineDecorators(mdMatch.groupValues[1])
            if (title.isNotBlank()) blocks += AiBlock.SectionHeader(title)
            continue
        }
        val bracketMatch = bracketHeaderRegex.matchEntire(line)
        if (bracketMatch != null) {
            flushParagraph()
            val title = stripInlineDecorators(bracketMatch.groupValues[1])
            val tail = bracketMatch.groupValues[2].trim()
            if (title.isNotBlank()) blocks += AiBlock.SectionHeader(title)
            if (tail.isNotBlank()) blocks += AiBlock.Paragraph(tail)
            continue
        }
        // Treat a standalone "**小标题**" or "**小标题**：内容" line as a readable section header.
        val boldMatch = boldOnlyHeaderRegex.matchEntire(line)
        if (boldMatch != null) {
            val candidate = stripInlineDecorators(boldMatch.groupValues[1])
            val tail = boldMatch.groupValues[2].trim()
            val endsWithColon = line.contains("：") || line.contains(":")
            if (candidate.isNotBlank() && (tail.isEmpty() || endsWithColon)) {
                flushParagraph()
                blocks += AiBlock.SectionHeader(candidate)
                if (tail.isNotBlank()) blocks += AiBlock.Paragraph(tail)
                continue
            }
        }
        if (line.startsWith(">")) {
            flushParagraph()
            val quoteText = line.removePrefix(">").trim()
            if (quoteText.isNotBlank()) blocks += AiBlock.Quote(quoteText)
            continue
        }
        val ulMatch = unorderedBulletRegex.matchEntire(line)
        if (ulMatch != null) {
            flushParagraph()
            blocks += AiBlock.Bullet("•", ulMatch.groupValues[1].trim())
            continue
        }
        val olMatch = orderedBulletRegex.matchEntire(line)
        if (olMatch != null) {
            val marker = olMatch.groupValues[1].trim()
            val body = olMatch.groupValues[2].trim()
            if (body.isNotBlank()) {
                flushParagraph()
                blocks += AiBlock.Bullet(marker, body)
                continue
            }
        }
        paragraphLines += line
    }
    flushParagraph()
    return blocks
}

internal fun groupAiSections(blocks: List<AiBlock>): List<AiSection> {
    if (blocks.isEmpty()) return emptyList()
    val sections = mutableListOf<AiSection>()
    var currentTitle: String? = null
    val currentBlocks = mutableListOf<AiBlock>()

    fun flush() {
        if (currentTitle != null || currentBlocks.isNotEmpty()) {
            sections += AiSection(currentTitle, currentBlocks.toList())
            currentTitle = null
            currentBlocks.clear()
        }
    }

    for (block in blocks) {
        when (block) {
            is AiBlock.SectionHeader -> {
                flush()
                currentTitle = block.title
            }
            AiBlock.Divider -> {
                if (currentBlocks.isNotEmpty()) currentBlocks += block
            }
            else -> currentBlocks += block
        }
    }
    flush()
    return sections
}

internal fun parseInlineRichText(
    text: String,
    accent: Color,
    codeBg: Color
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in inlineTokenRegex.findAll(text)) {
        if (match.range.first > cursor) {
            append(cleanStrayMarkdown(text.substring(cursor, match.range.first)))
        }
        val boldA = match.groups[2]?.value
        val boldB = match.groups[3]?.value
        val code = match.groups[4]?.value
        val linkText = match.groups[5]?.value
        val italic = match.groups[6]?.value
        when {
            boldA != null -> {
                val start = length
                append(boldA)
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = accent), start, length)
            }
            boldB != null -> {
                val start = length
                append(boldB)
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = accent), start, length)
            }
            code != null -> {
                val start = length
                append(" $code ")
                addStyle(
                    SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        background = codeBg
                    ),
                    start,
                    length
                )
            }
            linkText != null -> append(linkText)
            italic != null -> {
                val start = length
                append(italic)
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(cleanStrayMarkdown(text.substring(cursor)))
    }
}

private fun stripInlineDecorators(raw: String): String =
    raw.replace("**", "")
        .replace("__", "")
        .replace("`", "")
        .replace(Regex("^#+\\s*"), "")
        .trim()
        .trimEnd('：', ':')

private fun cleanStrayMarkdown(segment: String): String =
    segment.replace("**", "").replace("__", "")

/**
 * Renders AI assistant and question-explanation responses as clean, structured study sections
 * instead of raw Markdown punctuation.
 */
@Composable
fun AiFormattedContent(
    text: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val accent = AccentColor
    val codeBg = SoftAccent.copy(alpha = 0.72f)
    val sections = remember(text) { groupAiSections(parseAiBlocks(text)) }
    val bodySize = if (compact) 13.sp else 14.5.sp
    val bodyLineHeight = if (compact) 21.sp else 23.sp
    val titleSize = if (compact) 12.5.sp else 13.5.sp

    if (sections.isEmpty()) {
        Text(text.trim(), modifier = modifier, fontSize = bodySize, lineHeight = bodyLineHeight)
        return
    }

    val hasMultipleSections = sections.count { it.title != null } >= 1
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
    ) {
        sections.forEach { section ->
            if (section.title != null && hasMultipleSections) {
                Surface(
                    shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
                    color = if (compact) SoftAccent.copy(alpha = 0.25f) else CardSubtle,
                    border = BorderStroke(1.dp, Line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        Modifier.padding(
                            horizontal = if (compact) 10.dp else 12.dp,
                            vertical = if (compact) 8.dp else 10.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(width = 3.dp, height = if (compact) 12.dp else 14.dp)
                                    .background(accent, CircleShape)
                            )
                            Text(
                                section.title,
                                color = accent,
                                fontSize = titleSize,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        section.blocks.forEach { block ->
                            AiBlockRow(block, accent, codeBg, bodySize, bodyLineHeight, compact)
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp)) {
                    section.blocks.forEach { block ->
                        AiBlockRow(block, accent, codeBg, bodySize, bodyLineHeight, compact)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiBlockRow(
    block: AiBlock,
    accent: Color,
    codeBg: Color,
    bodySize: androidx.compose.ui.unit.TextUnit,
    bodyLineHeight: androidx.compose.ui.unit.TextUnit,
    compact: Boolean
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    when (block) {
        is AiBlock.SectionHeader -> {
            Text(
                block.title,
                color = accent,
                fontSize = bodySize,
                fontWeight = FontWeight.Bold
            )
        }
        is AiBlock.Paragraph -> {
            val styled = remember(block.text, accent, codeBg) {
                parseInlineRichText(block.text, accent, codeBg)
            }
            Text(styled, color = textColor, fontSize = bodySize, lineHeight = bodyLineHeight)
        }
        is AiBlock.Bullet -> {
            val styled = remember(block.text, accent, codeBg) {
                parseInlineRichText(block.text, accent, codeBg)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    block.marker,
                    color = accent,
                    fontSize = bodySize,
                    fontWeight = FontWeight.Bold,
                    lineHeight = bodyLineHeight,
                    modifier = Modifier.widthIn(min = if (block.marker == "•") 14.dp else 22.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    styled,
                    color = textColor,
                    fontSize = bodySize,
                    lineHeight = bodyLineHeight,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        is AiBlock.Quote -> {
            val styled = remember(block.text, accent, codeBg) {
                parseInlineRichText(block.text, accent, codeBg)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(SoftAccent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = if (compact) 6.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(if (compact) 16.dp else 20.dp)
                        .background(accent.copy(alpha = 0.7f), CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(styled, color = textColor, fontSize = bodySize, lineHeight = bodyLineHeight)
            }
        }
        AiBlock.Divider -> {
            HorizontalDivider(Modifier.padding(vertical = 2.dp), color = Line)
        }
    }
}
