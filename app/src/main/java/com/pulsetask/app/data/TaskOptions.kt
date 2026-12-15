// SPDX-License-Identifier: GPL-3.0-or-later
package com.pulsetask.app.data

import androidx.room.ColumnInfo
import org.json.JSONObject

enum class Delivery(val label: String) {
    NONE("No reminder"), SILENT("Silent notification"), NOTIFICATION("Notification"),
    ALARM("Alarm"), FULL_SCREEN("Full-screen alarm");

    val rings get() = this == ALARM || this == FULL_SCREEN
}

data class TaskOptions(
    @ColumnInfo(defaultValue = "-1") val archiveAfterDays: Int = -1,
    @ColumnInfo(defaultValue = "0") val dueMinute: Int = 0,
    @ColumnInfo(defaultValue = "NOTIFICATION") val delivery: Delivery = Delivery.NOTIFICATION,
    val taskSound: String? = null,
    val taskVibrate: Boolean? = null,
    val alarmMinutes: Int? = null,
    val snoozeMinutes: Int? = null,
    @ColumnInfo(defaultValue = "0") val trashOnCompletion: Boolean = false
) : java.io.Serializable {
    fun json(portable: Boolean = false) = JSONObject().apply {
        put("keep", if (portable && trashOnCompletion) -1 else archiveAfterDays)
        if (!portable) put("trashOnCompletion", trashOnCompletion)
        put("minute", dueMinute)
        put("mode", delivery.name)
        if (!portable || taskSound in listOf("pillsos", "system")) put("tone", taskSound)
        put("vibrate", taskVibrate)
        put("duration", alarmMinutes)
        put("snooze", snoozeMinutes)
    }

    companion object {
        fun read(json: JSONObject?, portable: Boolean = false): TaskOptions {
            if (json == null) return TaskOptions()
            val tone = json.optString("tone", "")
            return TaskOptions(
                json.optInt("keep", -1).coerceAtLeast(-1),
                json.optInt("minute").takeIf { it in 0..59 } ?: 0,
                Delivery.entries.find { it.name == json.optString("mode") } ?: Delivery.NOTIFICATION,
                tone.takeIf { it == "system" || it == "pillsos" ||
                    (!portable && it.startsWith("content://") && it.length <= 2048) },
                json.opt("vibrate") as? Boolean,
                json.optInt("duration").takeIf { it in 1..20 },
                json.optInt("snooze").takeIf { it in 1..1440 },
                !portable && json.optBoolean("trashOnCompletion", false)
            )
        }
    }
}

// Calendar components are applied before elapsed minutes. Old keys stay stable
// so edits can still cancel PendingIntents created by earlier versions.
data class EarlyOffset(
    val months: Int, val days: Int, val minutes: Long,
    val delivery: Delivery? = null, private val original: String? = null
) {
    val key get() = original ?: "C$months:$days:$minutes:" + (delivery?.name ?: "SAME")
    val label get() = buildList<String> {
        fun part(n: Long, unit: String) {
            if (n > 0) add("$n " + unit + if (n == 1L) "" else "s")
        }
        part(months.toLong(), "month")
        part(days.toLong(), "day")
        part(minutes / 60, "hour")
        part(minutes % 60, "minute")
    }.joinToString(" ")
    val compact get() = listOf(months to "mo", days to "d", (minutes / 60).toInt() to "h",
        (minutes % 60).toInt() to "min").filter { it.first > 0 }.joinToString(" ") { it.first.toString() + it.second }

    fun before(due: java.time.ZonedDateTime): java.time.ZonedDateTime =
        due.minusMonths(months.toLong()).minusDays(days.toLong()).minusMinutes(minutes)

    companion object {
        // Supports the full Android date picker range, including imported legacy offsets.
        fun parse(value: String): List<EarlyOffset> {
            if (value.startsWith("J")) {
                val n = value.drop(1).toIntOrNull()?.takeIf { it in 1..365 } ?: return emptyList()
                return listOf(EarlyOffset(0, n, 0, original = n.toString() + "D"))
            }
            return value.split(',').mapNotNull { item ->
                if (item.startsWith("C")) {
                    val parts = item.drop(1).split(':')
                    if (parts.size != 4) return@mapNotNull null
                    val m = parts[0].toIntOrNull()?.takeIf { it in 0..120000 } ?: return@mapNotNull null
                    val d = parts[1].toIntOrNull()?.takeIf { it in 0..7000000 } ?: return@mapNotNull null
                    val mins = parts[2].toLongOrNull()?.takeIf { it in 0..60000000 } ?: return@mapNotNull null
                    if (m + d + mins == 0L) return@mapNotNull null
                    val mode = if (parts[3] == "SAME") null else
                        Delivery.entries.find { it.name == parts[3] && it != Delivery.NONE } ?: return@mapNotNull null
                    return@mapNotNull EarlyOffset(m, d, mins, mode)
                }
                val n = item.dropLast(1).toIntOrNull()?.takeIf { it in 1..1000000 } ?: return@mapNotNull null
                when (item.lastOrNull()) {
                    'W' -> EarlyOffset(0, n * 7, 0, original = item)
                    'D' -> EarlyOffset(0, n, 0, original = item)
                    'H' -> EarlyOffset(0, 0, n * 60L, original = item)
                    'M' -> EarlyOffset(0, 0, n.toLong(), original = item)
                    else -> null
                }
            }.distinct()
        }
        fun encode(items: List<EarlyOffset>) = items.distinct().joinToString(",") { it.key }.ifEmpty { "J0" }
    }
}
