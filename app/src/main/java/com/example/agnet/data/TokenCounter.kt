package com.example.agnet.data

import kotlin.math.roundToInt

/**
 * Heuristic token counter.
 *
 * For CJK-heavy text we approximate 1 char ≈ 1.3 tokens; for Latin text 4 chars ≈ 1 token.
 * This is intentionally cheap so it runs on any device and is good enough for budget planning.
 */
object TokenCounter {

    /** Rough estimate for one string. */
    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var latin = 0
        var other = 0
        for (ch in text) {
            when {
                ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF -> cjk++
                ch.code in 0x0..0x7F -> latin++
                else -> other++
            }
        }
        val cjkTokens = (cjk * 1.3).roundToInt()
        val latinTokens = (latin / 4.0).roundToInt()
        val otherTokens = (other * 0.8).roundToInt()
        return cjkTokens + latinTokens + otherTokens
    }

    /** Estimate for a list of messages, including tool-call metadata. */
    fun estimate(messages: List<ChatMessage>): Int {
        var total = 0
        for (m in messages) {
            total += estimate(m.content)
            if (m.toolCalls.isNotEmpty()) {
                for (tc in m.toolCalls) {
                    total += estimate(tc.name + tc.arguments.toString())
                }
            }
            total += 4 // role + formatting overhead
        }
        return total
    }

    /** Quick size report for a whole session. */
    fun sessionReport(history: List<ChatMessage>): String {
        val byRole = mutableMapOf<String, Int>()
        for (m in history) byRole[m.role.name] = (byRole[m.role.name] ?: 0) + estimate(m.content)
        val total = estimate(history)
        return buildString {
            append("tokens≈").append(total).append('\n')
            for ((k, v) in byRole) {
                append(k).append(": ").append(v).append(" (~")
                append(if (total == 0) 0 else v * 100 / total).append("%)\n")
            }
        }
    }
}
