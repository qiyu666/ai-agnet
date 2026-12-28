package com.agnet.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agnet.app.ui.theme.LocalPalette
import kotlinx.coroutines.delay

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Numbered(val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data object Hr : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
}

object Markdown {
    private val orderedRe = Regex("^\\d+[.)]\\s+")
    private val bulletRe = Regex("^[-*+]\\s+")
    /** 表格分隔行：|---|---| 或 |:---:|---| */
    private val tableSepRe = Regex("^\\|[ \\-:]+\\|([ \\-:|]+)$")

    fun parse(src: String): List<MdBlock> {
        val lines = src.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<MdBlock>()
        val para = StringBuilder()
        val bullets = mutableListOf<String>()
        val numbered = mutableListOf<String>()
        val quote = mutableListOf<String>()

        fun flushPara() {
            if (para.isNotBlank()) blocks += MdBlock.Para(para.toString().trim())
            para.clear()
        }
        fun flushBullets() {
            if (bullets.isNotEmpty()) blocks += MdBlock.Bullets(bullets.toList())
            bullets.clear()
        }
        fun flushNumbered() {
            if (numbered.isNotEmpty()) blocks += MdBlock.Numbered(numbered.toList())
            numbered.clear()
        }
        fun flushQuote() {
            if (quote.isNotEmpty()) blocks += MdBlock.Quote(quote.joinToString("\n"))
            quote.clear()
        }
        fun flushAll() {
            flushPara(); flushBullets(); flushNumbered(); flushQuote()
        }

        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val line = raw.trim()
            when {
                line.startsWith("```") -> {
                    flushAll()
                    val lang = line.removePrefix("```").trim()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        if (code.isNotEmpty()) code.append('\n')
                        code.append(lines[i])
                        i++
                    }
                    blocks += MdBlock.Code(lang, code.toString())
                }
                line.isEmpty() -> flushAll()
                line.startsWith("#") -> {
                    flushAll()
                    val level = line.takeWhile { it == '#' }.length.coerceAtMost(6)
                    blocks += MdBlock.Heading(level, line.drop(level).trim())
                }
                line == "---" || line == "***" || line == "___" -> {
                    flushAll()
                    blocks += MdBlock.Hr
                }
                line.startsWith(">") -> {
                    flushPara(); flushBullets(); flushNumbered()
                    quote += line.removePrefix(">").trim()
                }
                bulletRe.containsMatchIn(line) -> {
                    flushPara(); flushNumbered(); flushQuote()
                    bullets += bulletRe.replaceFirst(line, "")
                }
                orderedRe.containsMatchIn(line) -> {
                    flushPara(); flushBullets(); flushQuote()
                    numbered += orderedRe.replaceFirst(line, "")
                }
                // 表格：连续的 | 开头行（第一行=表头，第二行=分隔行，之后=数据行）
                line.startsWith("|") && line.endsWith("|") -> {
                    flushAll()
                    val tableLines = mutableListOf<String>()
                    while (i < lines.size) {
                        val tl = lines[i].trim()
                        if (tl.startsWith("|") && tl.endsWith("|")) {
                            tableLines += tl
                            i++
                        } else break
                    }
                    i-- // 外层 i++ 会前进
                    // 解析：去掉首尾 |，按 | 分割
                    fun splitRow(s: String): List<String> =
                        s.removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
                    // 第二行是分隔行（|---|---|），跳过
                    val dataLines = tableLines.filterNot { tableSepRe.matches(it) }
                    if (dataLines.size >= 1) {
                        val header = splitRow(dataLines[0])
                        val rows = dataLines.drop(1).map { splitRow(it) }
                        if (header.isNotEmpty()) blocks += MdBlock.Table(header, rows)
                    }
                }
                else -> {
                    flushBullets(); flushNumbered(); flushQuote()
                    if (para.isNotEmpty()) para.append('\n')
                    para.append(line)
                }
            }
            i++
        }
        flushAll()
        return blocks
    }
}

private fun inlineMarkdown(src: String, textColor: Color, accent: Color, codeBg: Color): AnnotatedString =
    buildAnnotatedString {
        var i = 0
        val n = src.length
        while (i < n) {
            val c = src[i]
            when {
                c == '`' -> {
                    val end = src.indexOf('`', i + 1)
                    if (end > i + 1) {
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                color = accent,
                                background = codeBg
                            )
                        )
                        append(src.substring(i + 1, end))
                        pop()
                        i = end + 1
                    } else {
                        append(c); i++
                    }
                }
                src.startsWith("**", i) || src.startsWith("__", i) -> {
                    val marker = src.substring(i, i + 2)
                    val end = src.indexOf(marker, i + 2)
                    if (end > i + 2) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(inlineMarkdown(src.substring(i + 2, end), textColor, accent, codeBg))
                        pop()
                        i = end + 2
                    } else {
                        append(marker); i += 2
                    }
                }
                src.startsWith("~~", i) -> {
                    val end = src.indexOf("~~", i + 2)
                    if (end > i + 2) {
                        pushStyle(
                            SpanStyle(
                                textDecoration = TextDecoration.LineThrough,
                                color = textColor.copy(alpha = 0.7f)
                            )
                        )
                        append(inlineMarkdown(src.substring(i + 2, end), textColor, accent, codeBg))
                        pop()
                        i = end + 2
                    } else {
                        append("~~"); i += 2
                    }
                }
                c == '[' -> {
                    val close = src.indexOf(']', i + 1)
                    if (close > i && close + 1 < n && src[close + 1] == '(') {
                        val end = src.indexOf(')', close + 2)
                        if (end > close + 1) {
                            pushStyle(
                                SpanStyle(
                                    color = accent,
                                    textDecoration = TextDecoration.Underline
                                )
                            )
                            append(src.substring(i + 1, close))
                            pop()
                            i = end + 1
                        } else {
                            append(c); i++
                        }
                    } else {
                        append(c); i++
                    }
                }
                c == '*' || c == '_' -> {
                    val prevIsWord = i > 0 && (src[i - 1].isLetterOrDigit())
                    val nextIsSpace = i + 1 >= n || src[i + 1].isWhitespace()
                    if ((c == '_' && prevIsWord) || nextIsSpace) {
                        append(c); i++
                    } else {
                        val end = src.indexOf(c, i + 1)
                        val closesProperly = end > i + 1 &&
                            (end + 1 >= n || src[end + 1] != c) &&
                            !src[end - 1].isWhitespace()
                        if (closesProperly) {
                            pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                            append(inlineMarkdown(src.substring(i + 1, end), textColor, accent, codeBg))
                            pop()
                            i = end + 1
                        } else {
                            append(c); i++
                        }
                    }
                }
                c == '\\' && i + 1 < n -> {
                    append(src[i + 1]); i += 2
                }
                else -> {
                    append(c); i++
                }
            }
        }
    }

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 15.sp
) {
    val p = LocalPalette.current
    val blocks = remember(text) { Markdown.parse(text) }
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            when (block) {
                is MdBlock.Heading -> Text(
                    text = inlineMarkdown(block.text, p.text, p.accent, p.codeBg),
                    fontSize = when (block.level) {
                        1 -> 20.sp; 2 -> 18.sp; 3 -> 16.sp; 4 -> 15.sp; else -> 14.sp
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = p.text,
                    lineHeight = 26.sp
                )
                is MdBlock.Para -> Text(
                    text = inlineMarkdown(block.text, p.text, p.accent, p.codeBg),
                    fontSize = fontSize,
                    color = p.text,
                    lineHeight = fontSize * 1.55f
                )
                is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEach { item ->
                        Row {
                            Text("•", color = p.accent, fontSize = fontSize)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = inlineMarkdown(item, p.text, p.accent, p.codeBg),
                                fontSize = fontSize,
                                color = p.text,
                                lineHeight = fontSize * 1.5f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                is MdBlock.Numbered -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEachIndexed { idx, item ->
                        Row {
                            Text("${idx + 1}.", color = p.accent, fontSize = fontSize)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = inlineMarkdown(item, p.text, p.accent, p.codeBg),
                                fontSize = fontSize,
                                color = p.text,
                                lineHeight = fontSize * 1.5f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                is MdBlock.Quote -> Row {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(p.accent.copy(alpha = 0.7f))
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = inlineMarkdown(block.text, p.sub, p.accent, p.codeBg),
                        fontSize = fontSize * 0.95f,
                        color = p.sub,
                        lineHeight = fontSize * 1.5f,
                        modifier = Modifier.weight(1f)
                    )
                }
                is MdBlock.Code -> CodeBlock(block.lang, block.code)
                MdBlock.Hr -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .height(1.dp)
                        .background(p.border)
                )
                is MdBlock.Table -> {
                    // 简单表格：固定列宽，横向可滚，带上下边框
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, p.border, RoundedCornerShape(12.dp))
                            .padding(vertical = 6.dp)
                    ) {
                        // 表头
                        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                            block.header.forEach { cell ->
                                Text(
                                    text = cell,
                                    fontSize = fontSize * 0.85f,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.accent,
                                    modifier = Modifier.width(80.dp)
                                )
                            }
                        }
                        // 分隔线
                        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(1.dp).background(p.border))
                        // 数据行
                        block.rows.forEach { row ->
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 3.dp)) {
                                row.forEach { cell ->
                                    Text(
                                        text = cell,
                                        fontSize = fontSize * 0.85f,
                                        color = p.text,
                                        modifier = Modifier.width(80.dp)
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

@Composable
private fun CodeBlock(lang: String, code: String) {
    val p = LocalPalette.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    // aicode 风格内容卡：卡片底 + 1px 细线 + 等宽头部 + 复制文字按钮
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(p.card)
            .border(1.dp, p.hairline, RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = lang.ifBlank { "code" }.lowercase(),
                color = p.sub,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    }
                    .heightIn(min = 32.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = "复制代码",
                    tint = if (copied) p.good else p.sub,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (copied) "已复制" else "复制",
                    fontSize = 11.sp,
                    color = p.sub
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.hairline))
        Box(
            Modifier
                .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
                .background(p.codeBg)
                .horizontalScroll(rememberScrollState())
        ) {
            Text(
                text = code,
                color = p.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
fun TypingDots(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val transition = rememberInfiniteTransition(label = "typing")
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 600, delayMillis = i * 150),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dot$i"
            )
            Box(
                Modifier
                    .padding(horizontal = 2.5.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(p.accent.copy(alpha = alpha))
            )
        }
    }
}
