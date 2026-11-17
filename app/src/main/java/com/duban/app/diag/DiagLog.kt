package com.duban.app.diag

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Small ring log kept in one file, so the user can copy it out when USB debugging is unavailable. */
class DiagLog(
    private val file: File,
    private val maxLines: Int = 500,
    private val clock: () -> Instant = Instant::now,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val format = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    private val lineBreaks = Regex("[\\r\\n]+")

    @Synchronized
    fun log(tag: String, message: String) {
        val line = "${format.format(clock().atZone(zone))} [$tag] ${message.replace(lineBreaks, " ")}"
        // Logging must never take the app down with it.
        runCatching {
            val kept = (readAll() + line).takeLast(maxLines)
            file.writeText(kept.joinToString("\n", postfix = "\n"))
        }
    }

    @Synchronized
    fun readAll(): List<String> =
        runCatching { file.readLines().filter { it.isNotEmpty() } }.getOrDefault(emptyList())

    @Synchronized
    fun clear() {
        runCatching { file.writeText("") }
    }
}
