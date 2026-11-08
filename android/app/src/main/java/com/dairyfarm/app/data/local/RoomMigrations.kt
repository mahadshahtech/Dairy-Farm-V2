package com.dairyfarm.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit, non-destructive Room migrations.
 * Never drop existing sync/business tables during upgrades.
 */
object RoomMigrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `customers` (
                    `id` TEXT NOT NULL,
                    `farmId` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `phone` TEXT,
                    `address` TEXT,
                    `notes` TEXT,
                    `status` TEXT NOT NULL,
                    `defaultMilkRate` TEXT,
                    `serverVersion` INTEGER NOT NULL,
                    `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_farmId` ON `customers` (`farmId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_farmId_status` ON `customers` (`farmId`, `status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_farmId_name` ON `customers` (`farmId`, `name`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_syncState` ON `customers` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `milk_sales` (
                    `id` TEXT NOT NULL,
                    `farmId` TEXT NOT NULL,
                    `customerId` TEXT NOT NULL,
                    `saleDate` TEXT NOT NULL,
                    `litres` TEXT NOT NULL,
                    `rate` TEXT NOT NULL,
                    `amount` TEXT NOT NULL,
                    `saleType` TEXT NOT NULL,
                    `notes` TEXT,
                    `linkedPaymentId` TEXT,
                    `serverVersion` INTEGER NOT NULL,
                    `voided` INTEGER NOT NULL,
                    `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_sales_farmId` ON `milk_sales` (`farmId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_sales_farmId_saleDate` ON `milk_sales` (`farmId`, `saleDate`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_sales_farmId_customerId` ON `milk_sales` (`farmId`, `customerId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_sales_syncState` ON `milk_sales` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `customer_payments` (
                    `id` TEXT NOT NULL,
                    `farmId` TEXT NOT NULL,
                    `customerId` TEXT NOT NULL,
                    `milkSaleId` TEXT,
                    `paidOn` TEXT NOT NULL,
                    `amount` TEXT NOT NULL,
                    `method` TEXT NOT NULL,
                    `notes` TEXT,
                    `serverVersion` INTEGER NOT NULL,
                    `voided` INTEGER NOT NULL,
                    `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_farmId` ON `customer_payments` (`farmId`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_customer_payments_farmId_customerId` ON `customer_payments` (`farmId`, `customerId`)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_milkSaleId` ON `customer_payments` (`milkSaleId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_syncState` ON `customer_payments` (`syncState`)")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `expense_categories` (
                    `id` TEXT NOT NULL,
                    `farmId` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `isSystemDefault` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `serverVersion` INTEGER NOT NULL,
                    `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_categories_farmId` ON `expense_categories` (`farmId`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_expense_categories_farmId_status` ON `expense_categories` (`farmId`, `status`)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_categories_syncState` ON `expense_categories` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `expenses` (
                    `id` TEXT NOT NULL,
                    `farmId` TEXT NOT NULL,
                    `categoryId` TEXT NOT NULL,
                    `expenseDate` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `quantity` TEXT NOT NULL,
                    `unit` TEXT NOT NULL,
                    `rate` TEXT NOT NULL,
                    `amount` TEXT NOT NULL,
                    `notes` TEXT,
                    `receiptLocalPath` TEXT,
                    `receiptRemoteKey` TEXT,
                    `receiptContentType` TEXT,
                    `receiptUploadState` TEXT NOT NULL,
                    `serverVersion` INTEGER NOT NULL,
                    `voided` INTEGER NOT NULL,
                    `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL,
                    `createdByUserId` TEXT,
                    `updatedByUserId` TEXT,
                    `updatedAtMillis` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_farmId` ON `expenses` (`farmId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_farmId_expenseDate` ON `expenses` (`farmId`, `expenseDate`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_farmId_categoryId` ON `expenses` (`farmId`, `categoryId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_syncState` ON `expenses` (`syncState`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_receiptUploadState` ON `expenses` (`receiptUploadState`)")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `cattle` (
                    `id` TEXT NOT NULL,
                    `farmId` TEXT NOT NULL,
                    `tag` TEXT NOT NULL,
                    `name` TEXT,
                    `animalType` TEXT NOT NULL,
                    `breed` TEXT,
                    `dateOfBirth` TEXT,
                    `estimatedAgeYears` TEXT,
                    `acquisitionDate` TEXT,
                    `acquisitionCost` TEXT,
                    `gender` TEXT NOT NULL,
                    `lactationStatus` TEXT,
                    `productionStatus` TEXT,
                    `weightKg` TEXT,
                    `notes` TEXT,
                    `identificationDetails` TEXT,
                    `status` TEXT NOT NULL,
                    `photoLocalPath` TEXT,
                    `photoRemoteKey` TEXT,
                    `photoContentType` TEXT,
                    `photoUploadState` TEXT NOT NULL,
                    `serverVersion` INTEGER NOT NULL,
                    `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cattle_farmId` ON `cattle` (`farmId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cattle_farmId_status` ON `cattle` (`farmId`, `status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cattle_farmId_tag` ON `cattle` (`farmId`, `tag`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cattle_syncState` ON `cattle` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `milk_productions` (
                    `id` TEXT NOT NULL,
                    `farmId` TEXT NOT NULL,
                    `cattleId` TEXT NOT NULL,
                    `productionDate` TEXT NOT NULL,
                    `session` TEXT NOT NULL,
                    `litres` TEXT NOT NULL,
                    `notes` TEXT,
                    `serverVersion` INTEGER NOT NULL,
                    `voided` INTEGER NOT NULL,
                    `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL,
                    `createdByUserId` TEXT,
                    `updatedByUserId` TEXT,
                    `updatedAtMillis` INTEGER NOT NULL,
                    `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_productions_farmId` ON `milk_productions` (`farmId`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_milk_productions_farmId_productionDate` ON `milk_productions` (`farmId`, `productionDate`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_milk_productions_farmId_cattleId` ON `milk_productions` (`farmId`, `cattleId`)",
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS `index_milk_productions_farmId_cattleId_productionDate_session`
                ON `milk_productions` (`farmId`, `cattleId`, `productionDate`, `session`)
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_milk_productions_syncState` ON `milk_productions` (`syncState`)")
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `feed_types` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `name` TEXT NOT NULL,
                    `category` TEXT NOT NULL, `unit` TEXT NOT NULL, `unitCost` TEXT, `notes` TEXT,
                    `status` TEXT NOT NULL, `serverVersion` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_feed_types_farmId` ON `feed_types` (`farmId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_feed_types_syncState` ON `feed_types` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `feed_consumptions` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `feedTypeId` TEXT NOT NULL,
                    `cattleId` TEXT, `groupLabel` TEXT, `consumedOn` TEXT NOT NULL, `quantity` TEXT NOT NULL,
                    `estimatedCost` TEXT, `notes` TEXT, `serverVersion` INTEGER NOT NULL,
                    `voided` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, `syncState` TEXT NOT NULL,
                    `updatedAtMillis` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_feed_consumptions_farmId` ON `feed_consumptions` (`farmId`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_feed_consumptions_farmId_consumedOn` ON `feed_consumptions` (`farmId`, `consumedOn`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_feed_consumptions_farmId_cattleId` ON `feed_consumptions` (`farmId`, `cattleId`)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_feed_consumptions_syncState` ON `feed_consumptions` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `health_events` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `cattleId` TEXT NOT NULL,
                    `eventType` TEXT NOT NULL, `eventDate` TEXT NOT NULL, `title` TEXT NOT NULL,
                    `diagnosis` TEXT, `medication` TEXT, `dosage` TEXT, `veterinarian` TEXT, `notes` TEXT,
                    `treatmentCost` TEXT, `linkedExpenseId` TEXT, `followUpDate` TEXT, `nextDueDate` TEXT,
                    `serverVersion` INTEGER NOT NULL, `voided` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_health_events_farmId` ON `health_events` (`farmId`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_health_events_farmId_cattleId` ON `health_events` (`farmId`, `cattleId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_health_events_farmId_eventDate` ON `health_events` (`farmId`, `eventDate`)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_health_events_syncState` ON `health_events` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `breeding_events` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `cattleId` TEXT NOT NULL,
                    `eventType` TEXT NOT NULL, `eventDate` TEXT NOT NULL, `method` TEXT,
                    `sireOrSemenId` TEXT, `result` TEXT, `expectedCalvingDate` TEXT,
                    `pregnancyCheckDueDate` TEXT, `calfTag` TEXT, `calfGender` TEXT, `notes` TEXT,
                    `serverVersion` INTEGER NOT NULL, `voided` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_breeding_events_farmId` ON `breeding_events` (`farmId`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_breeding_events_farmId_cattleId` ON `breeding_events` (`farmId`, `cattleId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_breeding_events_farmId_eventDate` ON `breeding_events` (`farmId`, `eventDate`)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_breeding_events_syncState` ON `breeding_events` (`syncState`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `local_alert_states` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `alertKey` TEXT NOT NULL,
                    `status` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_local_alert_states_farmId_alertKey` ON `local_alert_states` (`farmId`, `alertKey`)",
            )
        }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `inventory_categories` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `name` TEXT NOT NULL,
                    `slug` TEXT, `sortOrder` INTEGER NOT NULL, `isSystemDefault` INTEGER NOT NULL,
                    `status` TEXT NOT NULL, `serverVersion` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_categories_farmId` ON `inventory_categories` (`farmId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_categories_farmId_status` ON `inventory_categories` (`farmId`, `status`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_categories_syncState` ON `inventory_categories` (`syncState`)",
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `inventory_items` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `categoryId` TEXT NOT NULL,
                    `name` TEXT NOT NULL, `baseUnit` TEXT NOT NULL, `conversionFactorsJson` TEXT NOT NULL,
                    `reorderLevel` TEXT NOT NULL, `notes` TEXT, `status` TEXT NOT NULL,
                    `serverVersion` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, `syncState` TEXT NOT NULL,
                    `createdByUserId` TEXT, `updatedAtMillis` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_items_farmId` ON `inventory_items` (`farmId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_items_farmId_categoryId` ON `inventory_items` (`farmId`, `categoryId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_items_farmId_status` ON `inventory_items` (`farmId`, `status`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_items_syncState` ON `inventory_items` (`syncState`)",
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `inventory_movements` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `itemId` TEXT NOT NULL,
                    `movementType` TEXT NOT NULL, `businessDate` TEXT NOT NULL, `entryQty` TEXT NOT NULL,
                    `entryUnit` TEXT NOT NULL, `qtyDeltaBase` TEXT NOT NULL, `unitCost` TEXT, `lineCost` TEXT,
                    `supplier` TEXT, `notes` TEXT, `linkedExpenseId` TEXT, `operationId` TEXT NOT NULL,
                    `serverVersion` INTEGER NOT NULL, `voided` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                    `syncState` TEXT NOT NULL, `createdByUserId` TEXT,
                    `updatedAtMillis` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_movements_farmId` ON `inventory_movements` (`farmId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_movements_farmId_itemId` ON `inventory_movements` (`farmId`, `itemId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_movements_farmId_businessDate` ON `inventory_movements` (`farmId`, `businessDate`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_movements_syncState` ON `inventory_movements` (`syncState`)",
            )
        }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `care_activities` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `activityType` TEXT NOT NULL,
                    `businessDate` TEXT NOT NULL, `businessAtIso` TEXT, `notes` TEXT,
                    `serverVersion` INTEGER NOT NULL, `syncState` TEXT NOT NULL,
                    `voided` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                    `createdByUserId` TEXT, `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_care_activities_farmId` ON `care_activities` (`farmId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_care_activities_farmId_businessDate` ON `care_activities` (`farmId`, `businessDate`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_care_activities_syncState` ON `care_activities` (`syncState`)",
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `care_activity_lines` (
                    `id` TEXT NOT NULL, `farmId` TEXT NOT NULL, `activityId` TEXT NOT NULL,
                    `cattleId` TEXT NOT NULL, `itemId` TEXT NOT NULL,
                    `entryQty` TEXT NOT NULL, `entryUnit` TEXT NOT NULL, `qtyBase` TEXT NOT NULL,
                    `dosageNote` TEXT, `sortOrder` INTEGER NOT NULL,
                    `voided` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_care_activity_lines_farmId` ON `care_activity_lines` (`farmId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_care_activity_lines_activityId` ON `care_activity_lines` (`activityId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_care_activity_lines_farmId_cattleId` ON `care_activity_lines` (`farmId`, `cattleId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_care_activity_lines_itemId` ON `care_activity_lines` (`itemId`)",
            )

            db.execSQL(
                "ALTER TABLE `inventory_movements` ADD COLUMN `activityId` TEXT",
            )
            db.execSQL(
                "ALTER TABLE `inventory_movements` ADD COLUMN `activityLineId` TEXT",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_inventory_movements_activityId` ON `inventory_movements` (`activityId`)",
            )
        }
    }

    val ALL = arrayOf(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
    )
}
