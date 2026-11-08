package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.entity.BreedingEventEntity
import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.HealthEventEntity
import com.dairyfarm.app.data.local.entity.LocalAlertStateEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

data class LocalAlert(
    val alertKey: String,
    val type: String,
    val severity: String,
    val title: String,
    val message: String,
    val dueDate: String?,
    val cattleId: String?,
    val cattleTag: String?,
    val actionLabel: String,
    val status: String,
)

data class AlertPrefs(
    val gestationDays: Int = BreedingDates.DEFAULT_GESTATION_DAYS,
    val pregnancyCheckDays: Int = BreedingDates.DEFAULT_PREGNANCY_CHECK_DAYS,
    val heatCycleDays: Int = BreedingDates.DEFAULT_HEAT_CYCLE_DAYS,
    val vaccinationLeadDays: Int = 7,
    val followUpLeadDays: Int = 3,
    val calvingLeadDays: Int = 14,
    val missingProductionLookbackDays: Int = 2,
    /** Fraction 0–1; default 0.30 = 30% drop vs trailing average. */
    val productionDropThreshold: BigDecimal = BigDecimal("0.30"),
    val alertsEnabled: Boolean = true,
)

object AlertCalculator {
    const val DISCLAIMER =
        "Operational reminder from farm records — not a veterinary diagnosis."

    fun compute(
        today: String,
        cattle: List<CattleEntity>,
        health: List<HealthEventEntity>,
        breeding: List<BreedingEventEntity>,
        productions: List<MilkProductionEntity>,
        states: List<LocalAlertStateEntity>,
        prefs: AlertPrefs = AlertPrefs(),
        includeDismissed: Boolean = false,
    ): List<LocalAlert> {
        if (!prefs.alertsEnabled) return emptyList()

        val tagOf = cattle.associate { it.id to it.tag }
        val stateMap = states.associate { it.alertKey to it.status }
        val out = mutableListOf<LocalAlert>()
        val todayDate = LocalDate.parse(today)

        for (h in health.filter { !it.voided && !it.deleted }) {
            h.nextDueDate?.let { due ->
                val lead = BreedingDates.addDays(today, prefs.vaccinationLeadDays)
                if (due <= lead) {
                    val overdue = due < today
                    out += alert(
                        key = "vacc_or_due:${h.id}:$due",
                        type = if (overdue) "OVERDUE_VACCINATION" else "UPCOMING_VACCINATION",
                        severity = if (overdue) "URGENT" else "WARNING",
                        title = if (overdue) "Overdue care date" else "Upcoming care date",
                        message = "${h.title} due $due",
                        due = due,
                        cattleId = h.cattleId,
                        tag = tagOf[h.cattleId],
                        action = "Open health record",
                        stateMap = stateMap,
                    )
                }
            }
            h.followUpDate?.let { due ->
                val lead = BreedingDates.addDays(today, prefs.followUpLeadDays)
                if (due <= lead) {
                    out += alert(
                        key = "followup:${h.id}:$due",
                        type = if (due < today) "OVERDUE_FOLLOW_UP" else "VET_FOLLOW_UP",
                        severity = if (due < today) "URGENT" else "WARNING",
                        title = "Veterinary follow-up",
                        message = "Follow-up for ${h.title} on $due",
                        due = due,
                        cattleId = h.cattleId,
                        tag = tagOf[h.cattleId],
                        action = "Review health",
                        stateMap = stateMap,
                    )
                }
            }
        }

        for (b in breeding.filter { !it.voided && !it.deleted }) {
            b.pregnancyCheckDueDate?.let { due ->
                val lead = BreedingDates.addDays(today, prefs.followUpLeadDays)
                if (due <= lead) {
                    out += alert(
                        key = "pregcheck:${b.id}:$due",
                        type = if (due < today) "OVERDUE_PREGNANCY_CHECK" else "PREGNANCY_CHECK",
                        severity = if (due < today) "URGENT" else "WARNING",
                        title = "Pregnancy check",
                        message = "Pregnancy check due $due",
                        due = due,
                        cattleId = b.cattleId,
                        tag = tagOf[b.cattleId],
                        action = "Record check result",
                        stateMap = stateMap,
                    )
                }
            }
            b.expectedCalvingDate?.let { due ->
                val lead = BreedingDates.addDays(today, prefs.calvingLeadDays)
                if (due <= lead) {
                    out += alert(
                        key = "calving:${b.id}:$due",
                        type = "EXPECTED_CALVING",
                        severity = if (due <= today) "URGENT" else "WARNING",
                        title = "Expected calving",
                        message = "Expected calving $due (${prefs.gestationDays}d gestation assumption)",
                        due = due,
                        cattleId = b.cattleId,
                        tag = tagOf[b.cattleId],
                        action = "Record calving",
                        stateMap = stateMap,
                    )
                }
            }
            if (b.eventType == "HEAT") {
                val nextHeat = BreedingDates.addDays(b.eventDate, prefs.heatCycleDays)
                val windowEnd = BreedingDates.addDays(today, 3)
                if (nextHeat <= windowEnd && nextHeat >= today) {
                    out += alert(
                        key = "heat:${b.cattleId}:$nextHeat",
                        type = "BREEDING_REMINDER",
                        severity = "INFO",
                        title = "Breeding / heat reminder",
                        message = "Possible heat window around $nextHeat (${prefs.heatCycleDays}-day cycle)",
                        due = nextHeat,
                        cattleId = b.cattleId,
                        tag = tagOf[b.cattleId],
                        action = "Record heat/breeding",
                        stateMap = stateMap,
                    )
                }
            }
        }

        val active = cattle.filter { !it.deleted && it.status == "ACTIVE" }
        for (i in 1..prefs.missingProductionLookbackDays) {
            val day = BreedingDates.addDays(today, -i)
            for (a in active) {
                val has = productions.any {
                    !it.voided && !it.deleted && it.cattleId == a.id && it.productionDate == day
                }
                if (!has) {
                    out += alert(
                        key = "missing_prod:${a.id}:$day",
                        type = "MISSING_PRODUCTION",
                        severity = "WARNING",
                        title = "Missing production entry",
                        message = "No production for ${a.tag} on $day",
                        due = day,
                        cattleId = a.id,
                        tag = a.tag,
                        action = "Add production",
                        stateMap = stateMap,
                    )
                }
            }
        }

        val yesterday = BreedingDates.addDays(today, -1)
        val weekStart = BreedingDates.addDays(yesterday, -6)
        val one = BigDecimal.ONE
        for (a in active) {
            val weekDays = productions
                .filter {
                    !it.voided && !it.deleted && it.cattleId == a.id &&
                        it.productionDate >= weekStart && it.productionDate <= yesterday
                }
                .groupBy { it.productionDate }
                .mapValues { (_, rows) ->
                    rows.fold(BigDecimal.ZERO) { acc, p -> acc.add(Money.parseVolume(p.litres)) }
                }
            val yLitres = weekDays[yesterday] ?: continue
            if (weekDays.size < 3) continue
            val prior = weekDays.filterKeys { it != yesterday }.values
            if (prior.isEmpty()) continue
            val avg = prior.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
                .divide(BigDecimal(prior.size), 6, RoundingMode.HALF_UP)
            if (avg <= BigDecimal.ZERO) continue
            val floor = avg.multiply(one.subtract(prefs.productionDropThreshold))
            if (yLitres < floor) {
                val pct = prefs.productionDropThreshold.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP)
                out += alert(
                    key = "prod_drop:${a.id}:$yesterday",
                    type = "PRODUCTION_DROP",
                    severity = "WARNING",
                    title = "Unusual production drop",
                    message = "${a.tag}: ${DisplayFormat.volumeLitres(yLitres.toPlainString())} yesterday vs ~${DisplayFormat.volumeLitres(avg.toPlainString())} avg (threshold ${pct}%)",
                    due = yesterday,
                    cattleId = a.id,
                    tag = a.tag,
                    action = "Review production",
                    stateMap = stateMap,
                )
            }
        }

        val unique = LinkedHashMap<String, LocalAlert>()
        for (a in out) unique[a.alertKey] = a
        return unique.values.filter { includeDismissed || it.status != "DISMISSED" }
            .sortedBy { it.dueDate ?: todayDate.toString() }
    }

    private fun alert(
        key: String,
        type: String,
        severity: String,
        title: String,
        message: String,
        due: String?,
        cattleId: String?,
        tag: String?,
        action: String,
        stateMap: Map<String, String>,
    ) = LocalAlert(
        alertKey = key,
        type = type,
        severity = severity,
        title = title,
        message = message,
        dueDate = due,
        cattleId = cattleId,
        cattleTag = tag,
        actionLabel = action,
        status = stateMap[key] ?: "UNREAD",
    )
}
