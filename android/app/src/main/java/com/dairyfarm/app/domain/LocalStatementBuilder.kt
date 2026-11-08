package com.dairyfarm.app.domain

import com.dairyfarm.app.data.local.entity.CustomerEntity
import com.dairyfarm.app.data.local.entity.CustomerPaymentEntity
import com.dairyfarm.app.data.local.entity.MilkSaleEntity
import java.math.BigDecimal

data class CustomerStatementLocal(
    val farmName: String,
    val customerName: String,
    val fromDate: String,
    val toDate: String,
    val openingBalance: String,
    val closingBalance: String,
    val totalLitres: String,
    val totalBilled: String,
    val totalCollected: String,
    val outstanding: String,
    val reconciliationOk: Boolean,
    val provisional: Boolean,
    val lineCount: Int,
)

object LocalStatementBuilder {
    fun build(
        farmName: String,
        customer: CustomerEntity,
        sales: List<MilkSaleEntity>,
        payments: List<CustomerPaymentEntity>,
        fromDate: String,
        toDate: String,
        provisional: Boolean,
    ): CustomerStatementLocal {
        fun activeSale(s: MilkSaleEntity) = !s.voided && !s.deleted
        fun activePay(p: CustomerPaymentEntity) = !p.voided && !p.deleted

        val openingBilled = sales
            .filter { activeSale(it) && it.saleDate < fromDate }
            .fold(BigDecimal.ZERO) { a, s -> a.add(Money.parse(s.amount)) }
        val openingPaid = payments
            .filter { activePay(it) && it.paidOn < fromDate }
            .fold(BigDecimal.ZERO) { a, p -> a.add(Money.parse(p.amount)) }
        val opening = openingBilled.subtract(openingPaid)

        val periodSales = sales.filter {
            activeSale(it) && it.saleDate >= fromDate && it.saleDate <= toDate
        }
        val periodPays = payments.filter {
            activePay(it) && it.paidOn >= fromDate && it.paidOn <= toDate
        }
        val billed = periodSales.fold(BigDecimal.ZERO) { a, s -> a.add(Money.parse(s.amount)) }
        val collected = periodPays.fold(BigDecimal.ZERO) { a, p -> a.add(Money.parse(p.amount)) }
        val litres = periodSales.fold(BigDecimal.ZERO) { a, s -> a.add(Money.parseVolume(s.litres)) }
        val closing = opening.add(billed).subtract(collected)
        val check = opening.add(billed).subtract(collected)

        return CustomerStatementLocal(
            farmName = farmName,
            customerName = customer.name,
            fromDate = fromDate,
            toDate = toDate,
            openingBalance = Money.money2(opening),
            closingBalance = Money.money2(closing),
            totalLitres = Money.volume3(litres),
            totalBilled = Money.money2(billed),
            totalCollected = Money.money2(collected),
            outstanding = Money.money2(closing),
            reconciliationOk = Money.money2(check) == Money.money2(closing),
            provisional = provisional,
            lineCount = periodSales.size + periodPays.size,
        )
    }
}
