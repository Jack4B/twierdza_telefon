package io.github.jack4b.shield.engine.feed

/** Typ rekordu w pliku reguł. */
enum class RuleRecordType(val csv: String) { NUMBER("number"), PREFIX("prefix"), KEYWORD("keyword"), TRUSTED_SENDER("trusted_sender") }

/** Lista dla numerów/prefiksów; dla słów i nadawców ignorowana. */
enum class RuleRecordList(val csv: String) { BLOCK("block"), ALLOW("allow") }

data class RuleRecord(val type: RuleRecordType, val list: RuleRecordList, val value: String)

/**
 * Prosty, czytelny format eksportu/importu reguł:
 * ```
 * type,list,value
 * number,block,+48221112233
 * prefix,block,+4470
 * keyword,block,fotowoltaika
 * trusted_sender,allow,+48 600 111 222
 * ```
 * Import przyjmuje też zwykłą listę numerów (jeden w linii) — jako blokady.
 */
object RulesCsv {

    const val HEADER = "type,list,value"

    data class ParseResult(val records: List<RuleRecord>, val skippedLines: List<Int>)

    fun write(records: List<RuleRecord>): String = buildString {
        appendLine(HEADER)
        records.forEach { appendLine("${it.type.csv},${it.list.csv},${escape(it.value)}") }
    }

    fun parse(text: String): ParseResult {
        val records = mutableListOf<RuleRecord>()
        val skipped = mutableListOf<Int>()
        text.removePrefix("﻿").lineSequence().forEachIndexed { index, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.equals(HEADER, ignoreCase = true)) return@forEachIndexed
            val record = parseLine(line)
            if (record != null) records += record else skipped += index + 1
        }
        return ParseResult(records.distinct(), skipped)
    }

    private fun parseLine(line: String): RuleRecord? {
        val fields = split(line)
        if (fields.size >= 3) {
            val type = RuleRecordType.entries.firstOrNull { it.csv == fields[0].trim().lowercase() } ?: return null
            val list = RuleRecordList.entries.firstOrNull { it.csv == fields[1].trim().lowercase() } ?: return null
            val value = fields.drop(2).joinToString(",").trim()
            return value.takeIf { it.isNotEmpty() }?.let { RuleRecord(type, list, it) }
        }
        // Gołe numery: "+48 600 123 456" — przynajmniej 3 cyfry, tylko znaki numeru.
        val bare = fields.first().trim()
        return if (bare.matches(Regex("^[+0-9 ()./-]+$")) && bare.count { it.isDigit() } >= 3) {
            RuleRecord(RuleRecordType.NUMBER, RuleRecordList.BLOCK, bare)
        } else {
            null
        }
    }

    /** Podział CSV z obsługą pól w cudzysłowie (słowa kluczowe mogą zawierać przecinki). */
    private fun split(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    private fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
}
