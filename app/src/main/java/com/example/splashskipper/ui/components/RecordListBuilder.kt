package com.example.splashskipper.ui.components

import com.example.splashskipper.data.SkipRecord
import java.time.LocalDate

/**
 * One item per day header + one item per record, so LazyColumn only composes visible records.
 * Every entry key is unique (duplicate/corrupt record ids are disambiguated).
 */
sealed interface RecordListEntry {
    val key: String

    data class DayHeader(
        val date: LocalDate,
        val label: String,
        override val key: String
    ) : RecordListEntry

    data class RecordItem(
        val record: SkipRecord,
        val isFirstInDay: Boolean,
        val isLastInDay: Boolean,
        override val key: String
    ) : RecordListEntry
}

fun buildRecordListEntries(
    records: List<SkipRecord>,
    today: LocalDate
): List<RecordListEntry> {
    val grouped = LinkedHashMap<LocalDate, MutableList<SkipRecord>>()
    for (record in records) {
        grouped.getOrPut(recordLocalDate(record.timestampMs)) { ArrayList() }.add(record)
    }
    val usedKeys = HashSet<String>()
    fun uniqueKey(base: String): String {
        if (usedKeys.add(base)) return base
        var i = 1
        while (true) {
            val candidate = "$base#$i"
            if (usedKeys.add(candidate)) return candidate
            i++
        }
    }
    val entries = ArrayList<RecordListEntry>(records.size + grouped.size)
    for ((date, dayRecords) in grouped) {
        entries += RecordListEntry.DayHeader(
            date = date,
            label = formatDayLabel(date, today),
            key = uniqueKey("day-$date")
        )
        dayRecords.forEachIndexed { index, record ->
            entries += RecordListEntry.RecordItem(
                record = record,
                isFirstInDay = index == 0,
                isLastInDay = index == dayRecords.lastIndex,
                key = uniqueKey("record-${record.id}")
            )
        }
    }
    return entries
}
