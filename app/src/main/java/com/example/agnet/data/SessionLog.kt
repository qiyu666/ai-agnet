package com.example.agnet.data

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Append-only log of agent runs. One human-readable line per event, grouped by month.
 * Files live under <filesDir>/log/agent-YYYYMM.log.
 */
class SessionLog(private val root: File) {

    private val tsFmt = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
    private val monFmt = DateTimeFormatter.ofPattern("yyyyMM").withZone(ZoneId.systemDefault())

    init { root.mkdirs() }

    fun log(kind: String, payload: String) {
        val now = Instant.now()
        val f = File(root, "agent-" + monFmt.format(now) + ".log")
        val line = "%s %s %s%n".format(tsFmt.format(now), kind, payload.replace("\n", "\\n"))
        f.appendText(line)
    }

    fun tail(n: Int = 200): List<String> {
        val files = root.listFiles()
            ?.filter { it.name.startsWith("agent-") }
            ?.sortedByDescending { it.name }
            ?: emptyList()
        val lines = mutableListOf<String>()
        for (f in files) {
            lines.addAll(f.readLines())
            if (lines.size >= n * 2) break
        }
        return lines.takeLast(n)
    }

    fun clear() {
        root.listFiles()?.forEach { if (it.name.startsWith("agent-")) it.delete() }
    }
}
