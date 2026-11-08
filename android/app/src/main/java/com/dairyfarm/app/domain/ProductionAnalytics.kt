package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.entity.CattleEntity
import com.dairyfarm.app.data.local.entity.MilkProductionEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import java.math.BigDecimal
import java.math.RoundingMode

data class AnimalProductionTotal(
    val cattleId: String,
    val tag: String,
    val name: String?,
    val totalLitres: String,
    val entryCount: Int,
    val daysRecorded: Int,
)

data class ProductionAnalyticsSnapshot(
    val fromDate: String,
    val toDate: String,
    val totalLitresProduced: String,
    val litresSold: String,
    /** Produced − sold; not wastage or inventory. */
    val unreconciledVolume: String,
    val bySession: Map<String, String>,
    val activeMilkingCattleCount: Int,
    val animalsWithProduction: List<AnimalProductionTotal>,
    val highestProducers: List<AnimalProductionTotal>,
    val lowestProducers: List<AnimalProductionTotal>,
    val dailyTrend: List<Pair<String, String>>,
    val averageDailyOnRecordedDays: String?,
    val isProvisional: Boolean,
)

object ProductionAnalytics {
    fun compute(
        fromDate: String,
        toDate: String,
        productions: List<MilkProductionEntity>,
        sales: List<MilkSaleEntity>,
        cattle: List<CattleEntity>,
    ): ProductionAnalyticsSnapshot {
        val valid = productions.filter {
            !it.voided && !it.deleted && it.productionDate >= fromDate && it.productionDate <= toDate
        }
        val cattleMap = cattle.associateBy { it.id }
        val byAnimal = valid.groupBy { it.cattleId }.map { (cattleId, rows) ->
            val c = cattleMap[cattleId]
            AnimalProductionTotal(
                cattleId = cattleId,
                tag = c?.tag ?: "?",
                name = c?.name,
                totalLitres = Money.sumVolumes(rows.map { it.litres }),
                entryCount = rows.size,
                daysRecorded = rows.map { it.productionDate }.toSet().size,
            )
        }.sortedByDescending { Money.parseVolume(it.totalLitres) }

        val sessions = listOf("MORNING", "AFTERNOON", "EVENING").associateWith { session ->
            Money.sumVolumes(valid.filter { it.session == session }.map { it.litres })
        }

        val produced = Money.sumVolumes(valid.map { it.litres })
        val sold = Money.sumVolumes(
            sales.filter {
                !it.voided && !it.deleted && it.saleDate >= fromDate && it.saleDate <= toDate
            }.map { it.litres },
        )
        val unreconciled = Money.volume3(
            Money.parseVolume(produced).subtract(Money.parseVolume(sold)),
        )

        val days = valid.map { it.productionDate }.toSet()
        val avg = if (days.isNotEmpty()) {
            Money.volume3(
                Money.parseVolume(produced).divide(
                    BigDecimal(days.size),
                    3,
                    RoundingMode.HALF_UP,
                ),
            )
        } else {
            null
        }

        val trend = valid.groupBy { it.productionDate }.toSortedMap().map { (date, rows) ->
            date to Money.sumVolumes(rows.map { it.litres })
        }

        val provisional = valid.any {
            it.syncState == com.dairyfarm.app.data.local.LocalSyncState.SAVED_OFFLINE ||
                it.syncState == com.dairyfarm.app.data.local.LocalSyncState.NEEDS_ATTENTION
        }

        return ProductionAnalyticsSnapshot(
            fromDate = fromDate,
            toDate = toDate,
            totalLitresProduced = produced,
            litresSold = sold,
            unreconciledVolume = unreconciled,
            bySession = sessions,
            activeMilkingCattleCount = cattle.count { !it.deleted && it.status == "ACTIVE" },
            animalsWithProduction = byAnimal,
            highestProducers = byAnimal.take(5),
            lowestProducers = byAnimal.asReversed().take(5),
            dailyTrend = trend,
            averageDailyOnRecordedDays = avg,
            isProvisional = provisional,
        )
    }
}
