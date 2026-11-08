package com.dairyfarm.app.data.sync

data class DefaultExpenseCategory(val slug: String, val name: String)

object ExpenseDefaults {
    val CATEGORIES = listOf(
        DefaultExpenseCategory("feed_fodder", "Feed & Fodder"),
        DefaultExpenseCategory("medication_veterinary", "Medication & Veterinary"),
        DefaultExpenseCategory("insemination_breeding", "Insemination & Breeding"),
        DefaultExpenseCategory("labour_salaries", "Labour & Salaries"),
        DefaultExpenseCategory("maintenance_repairs", "Maintenance & Repairs"),
        DefaultExpenseCategory("electricity_utilities", "Electricity & Utilities"),
        DefaultExpenseCategory("transport", "Transport"),
        DefaultExpenseCategory("equipment", "Equipment"),
        DefaultExpenseCategory("other_expenses", "Other Expenses"),
    )

    /** @deprecated use CATEGORIES */
    val NAMES: List<String> get() = CATEGORIES.map { it.name }
}
