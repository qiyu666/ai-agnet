package com.example.agnet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A parsed markdown chunk: a fenced code block or a prose block. */
private sealed class Segment {
    data class Code(val lang: String, val body: String) : Segment()
    data class Prose(val body: String) : Segment()
}

/**
 * Lightweight, dependency-free markdown renderer tuned for LLM output:
 * fenced code blocks (monospaced), headings, bullet/ordered lists, links,
 * horizontal rules and tables (rendered monospaced).
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    fontSize: TextUnit = 14.sp
) {
    val segments = remember(text) { splitSegments(text) }
    Column(modifier = modifier.fillMaxWidth()) {
        segments.forEach { seg ->
            when (seg) {
                is Segment.Code -> CodeBlock(seg.lang, seg.body)
                is Segment.Prose -> ProseBlock(seg.body, color, fontSize)
            }
        }
    }
}

/** Split a document into alternating code / prose segments on ``` fences. */
private fun splitSegments(text: String): List<Segment> {
    val out = mutableListOf<Segment>()
    val lines = text.lines()
    val prose = StringBuilder()
    var i = 0
    var inCode = false
    var codeLang = ""
    val codeBody = StringBuilder()
    fun flushProse() {
        val s = prose.toString().trim('\n')
        if (s.isNotBlank()) out.add(Segment.Prose(s))
        prose.clear()
    }
    while (i < lines.size) {
        val line = lines[i]
        val isFence = line.trimStart().startsWith("```")
        if (!inCode && isFence) {
            flushProse()
            inCode = true
            codeLang = line.trimStart().removePrefix("```").trim()
            codeBody.clear()
        } else if (inCode && isFence) {
            out.add(Segment.Code(codeLang, codeBody.toString().trimEnd('\n')))
            inCode = false
        } else if (inCode) {
            codeBody.appendLine(line)
        } else {
            prose.appendLine(line)
        }
        i++
    }
    if (inCode) out.add(Segment.Code(codeLang, codeBody.toString().trimEnd('\n')))
    flushProse()
    return out
}

@Composable
private fun CodeBlock(lang: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .padding(vertical = 4.dp)
    ) {
        if (lang.isNotBlank()) {
            Text(
                lang,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        Text(
            body.trimEnd(),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProseBlock(body: String, color: Color, fontSize: TextUnit) {
    val lines = body.lines()
    Column(Modifier.fillMaxWidth()) {
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val t = raw.trim()
            when {
                t.isEmpty() -> {
                    Spacer(Modifier.height(6.dp))
                    i++
                }
                t == "---" || t == "***" || t == "___" -> {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    i++
                }
                t.startsWith("### ") -> {
                    Heading(t.removePrefix("### "), fontSize, color)
                    i++
                }
                t.startsWith("## ") -> {
                    Heading(t.removePrefix("## "), fontSize, color)
                    i++
                }
                t.startsWith("# ") -> {
                    Heading(t.removePrefix("# "), fontSize, color)
                    i++
                }
                t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ") -> {
                    Bullet(stripInline(t.substring(2)), color, fontSize)
                    i++
                }
                Regex("""^\d+[.)]\s""").containsMatchIn(t) -> {
                    val prefix = Regex("""^\d+[.)]\s""").find(t)!!.value
                    Bullet("$prefix ${stripInline(Regex("""^\d+[.)]\s(.*)""").find(t)?.groupValues?.get(1) ?: "")}", color, fontSize)
                    i++
                }
                t.startsWith("|") -> {
                    val tbl = StringBuilder()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        val row = lines[i].trim()
                        if (!row.all { c -> c in setOf('|', '-', ' ', ':') }) tbl.appendLine(row)
                        i++
                    }
                    Text(
                        tbl.toString().trimEnd('\n'),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = color,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                else -> {
                    Text(
                        stripInline(t),
                        color = color,
                        fontSize = fontSize,
                        modifier = Modifier.padding(vertical = 1.dp),
                        softWrap = true
                    )
                    i++
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, fontSize: TextUnit, color: Color) {
    Text(
        text,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize * 1.2f,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
}

@Composable
private fun Bullet(text: String, color: Color, fontSize: TextUnit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 1.dp, bottom = 1.dp, start = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("•", color = MaterialTheme.colorScheme.primary, fontSize = fontSize)
        Text(
            text,
            color = color,
            fontSize = fontSize,
            modifier = Modifier.padding(start = 4.dp),
            softWrap = true
        )
    }
}

/** Strip inline markdown markers (bold, code ticks, links) leaving readable text. */
private fun stripInline(s: String): String = s
    .replace("**", "")
    .replace("`", "")
    .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
