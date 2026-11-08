package com.dairyfarm.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Farm-calendar helpers. Prefer [farmTimezone] from session (`Asia/Karachi` default)
 * so "today" matches the server `farmLocalDate` boundary.
 */
object FarmDates {
    private val ymd: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun zoneId(farmTimezone: String?): ZoneId =
        runCatching { ZoneId.of(farmTimezone?.takeIf { it.isNotBlank() } ?: "Asia/Karachi") }
            .getOrDefault(ZoneId.of("Asia/Karachi"))

    /** YYYY-MM-DD in the farm timezone for [instant] (default now). */
    fun today(farmTimezone: String?, instant: Instant = Instant.now()): String =
        instant.atZone(zoneId(farmTimezone)).toLocalDate().format(ymd)

    fun parseOrNull(value: String): LocalDate? =
        runCatching { LocalDate.parse(value.trim(), ymd) }.getOrNull()

    fun isYmd(value: String): Boolean = value.matches(Regex("""\d{4}-\d{2}-\d{2}"""))

    fun yearMonthOf(ymdDate: String): String = ymdDate.take(7)
}
