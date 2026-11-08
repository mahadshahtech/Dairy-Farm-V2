package com.dairyfarm.app.data.sync

import retrofit2.http.GET
import retrofit2.http.Query

interface FinanceApi {
    @GET("v1/finance/dashboard")
    suspend fun dashboard(@Query("date") date: String? = null): Map<String, Any?>

    @GET("v1/finance/daily")
    suspend fun daily(@Query("date") date: String? = null): Map<String, Any?>

    @GET("v1/finance/pnl")
    suspend fun pnl(
        @Query("yearMonth") yearMonth: String? = null,
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
    ): Map<String, Any?>

    @GET("v1/finance/expenses-breakdown")
    suspend fun expensesBreakdown(
        @Query("fromDate") fromDate: String,
        @Query("toDate") toDate: String,
    ): Map<String, Any?>

    @GET("v1/finance/trends")
    suspend fun trends(@Query("months") months: Int = 6): Map<String, Any?>

    @GET("v1/finance/summary")
    suspend fun summary(
        @Query("yearMonth") yearMonth: String? = null,
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
    ): Map<String, Any?>
}
