package com.dairyfarm.app.domain

import java.time.LocalDate

/**
 * Documented breeding calendar assumptions (override via alert preferences on server):
 * - gestationDays default 280
 * - pregnancyCheckDaysAfterBreeding default 30
 * - heatCycleDays default 21
 */
object BreedingDates {
    const val DEFAULT_GESTATION_DAYS = 280
    const val DEFAULT_PREGNANCY_CHECK_DAYS = 30
    const val DEFAULT_HEAT_CYCLE_DAYS = 21

    fun addDays(ymd: String, days: Int): String =
        LocalDate.parse(ymd).plusDays(days.toLong()).toString()

    fun expectedCalving(breedingDate: String, gestationDays: Int = DEFAULT_GESTATION_DAYS): String =
        addDays(breedingDate, gestationDays)

    fun pregnancyCheckDue(
        breedingDate: String,
        checkDays: Int = DEFAULT_PREGNANCY_CHECK_DAYS,
    ): String = addDays(breedingDate, checkDays)
}
