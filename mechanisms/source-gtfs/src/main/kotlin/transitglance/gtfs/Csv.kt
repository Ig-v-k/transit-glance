package transitglance.gtfs

import java.io.BufferedReader

/**
 * Минимальный потоковый CSV (RFC 4180 без переносов строк внутри полей, как в GTFS).
 * Потоковый, чтобы файл stop_times (десятки МБ) не грузился в память телефона целиком.
 */
internal class CsvReader(private val reader: BufferedReader) {
    private val header: Map<String, Int> = parseLine(reader.readLine()?.removePrefix("﻿") ?: "")
        .withIndex().associate { (index, name) -> name.trim() to index }

    fun forEachRow(action: (CsvRow) -> Unit) {
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isBlank()) continue
            action(CsvRow(header, parseLine(line)))
        }
    }

    companion object {
        fun parseLine(line: String): List<String> {
            val fields = ArrayList<String>()
            val current = StringBuilder()
            var inQuotes = false
            var index = 0
            while (index < line.length) {
                val character = line[index]
                when {
                    inQuotes && character == '"' && index + 1 < line.length && line[index + 1] == '"' -> {
                        current.append('"'); index++
                    }
                    character == '"' -> inQuotes = !inQuotes
                    character == ',' && !inQuotes -> { fields += current.toString(); current.setLength(0) }
                    else -> current.append(character)
                }
                index++
            }
            fields += current.toString()
            return fields
        }
    }
}

internal class CsvRow(private val header: Map<String, Int>, private val fields: List<String>) {
    operator fun get(column: String): String = header[column]?.let { fields.getOrNull(it) } ?: ""
}
