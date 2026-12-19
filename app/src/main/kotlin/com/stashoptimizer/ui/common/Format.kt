package com.stashoptimizer.ui.common

import java.text.NumberFormat
import kotlin.math.abs

private val numbers: NumberFormat get() = NumberFormat.getIntegerInstance()

fun fmt(n: Int): String = numbers.format(n)

/** "87 Metal Parts, 12 Wires" */
fun listQ(m: Map<String, Int>, name: (String) -> String): String =
    m.entries.joinToString(", ") { (id, q) -> "${fmt(q)} ${name(id)}" }

fun plural(n: Int, one: String, many: String = one + "s") = "${fmt(n)} ${if (n == 1) one else many}"

/** "just now", "5 minutes ago", "3 hours ago", "2 days ago" */
fun ago(then: Long, now: Long = System.currentTimeMillis()): String {
    val mins = abs(now - then) / 60_000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "${plural(mins.toInt(), "minute")} ago"
        mins < 60 * 24 -> "${plural((mins / 60).toInt(), "hour")} ago"
        else -> "${plural((mins / (60 * 24)).toInt(), "day")} ago"
    }
}
