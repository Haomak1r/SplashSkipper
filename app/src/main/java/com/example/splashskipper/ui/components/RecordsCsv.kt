package com.example.splashskipper.ui.components

import com.example.splashskipper.data.SkipRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * UTF-8 BOM prepended by the CSV exporter (not by [buildRecordsCsv]) so spreadsheet apps such as
 * Excel detect UTF-8 and display Chinese headers/labels correctly.
 */
const val CSV_UTF8_BOM: String = "\uFEFF"

private val CSV_TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private val CSV_FILE_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
private val CSV_HEADER = listOf("时间", "包名", "结果", "候选类型", "规则ID", "原因代码")

/** Export file name, e.g. `SplashSkipper-records-20261222.csv`. */
fun recordsCsvFileName(today: LocalDate = LocalDate.now()): String =
    "SplashSkipper-records-${today.format(CSV_FILE_DATE)}.csv"

/**
 * Builds an RFC 4180 CSV document for [records] WITHOUT a BOM (the exporter prepends
 * [CSV_UTF8_BOM] when writing the file).
 *
 * Columns: 时间,包名,结果,候选类型,规则ID,原因代码.
 * - 时间: local time formatted `yyyy-MM-dd HH:mm:ss`;
 * - 结果 / 候选类型: existing Chinese labels ([com.example.splashskipper.data.RecordResult.label]
 *   and [candidateTypeLabel]); empty when absent;
 * - 规则ID / 原因代码: raw stored codes, empty when absent.
 *
 * Ordering: newest first by timestamp (stable for equal timestamps, matching the storage/display
 * order). Every row, including the header and the last row, ends with CRLF (`\r\n`). Empty input
 * yields the header row only. No screen text/contentDescription/node tree is ever exported (the
 * records themselves never contain them).
 */
fun buildRecordsCsv(records: List<SkipRecord>): String {
    val sb = StringBuilder()
    sb.append(CSV_HEADER.joinToString(",") { escapeCsvField(it) }).append("\r\n")
    for (record in records.sortedByDescending { it.timestampMs }) {
        val row = listOf(
            formatCsvTimestamp(record.timestampMs),
            record.packageName,
            record.result.label,
            candidateTypeLabel(record.candidateType).orEmpty(),
            record.ruleId.orEmpty(),
            record.reasonCode.orEmpty()
        )
        sb.append(row.joinToString(",") { escapeCsvField(it) }).append("\r\n")
    }
    return sb.toString()
}

private fun formatCsvTimestamp(timestampMs: Long): String =
    Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()).format(CSV_TIMESTAMP_FORMATTER)

/** RFC 4180 escaping: quote fields containing comma, quote, CR or LF; double inner quotes. */
internal fun escapeCsvField(value: String): String {
    val needsQuotes = value.any { it == ',' || it == '"' || it == '\r' || it == '\n' }
    return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
}
