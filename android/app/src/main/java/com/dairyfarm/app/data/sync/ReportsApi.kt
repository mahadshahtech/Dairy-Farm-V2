package com.dairyfarm.app.data.sync

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface ReportsApi {
    @GET("v1/reports/types")
    suspend fun types(): Map<String, Any?>

    @GET("v1/reports/statement")
    suspend fun statement(
        @Query("customerId") customerId: String,
        @Query("yearMonth") yearMonth: String? = null,
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
    ): Map<String, Any?>

    @POST("v1/reports/invoices")
    suspend fun createInvoice(@Body body: Map<String, String>): Map<String, Any?>

    @GET("v1/reports/invoices/{id}")
    suspend fun getInvoice(@Path("id") id: String): Map<String, Any?>

    @Streaming
    @GET("v1/reports/invoices/{id}/pdf")
    suspend fun invoicePdf(@Path("id") id: String): Response<ResponseBody>

    @Streaming
    @GET("v1/reports/export.xlsx")
    suspend fun exportXlsx(
        @Query("reportType") reportType: String,
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
        @Query("yearMonth") yearMonth: String? = null,
        @Query("customerId") customerId: String? = null,
    ): Response<ResponseBody>

    @Streaming
    @GET("v1/reports/export.pdf")
    suspend fun exportPdf(
        @Query("reportType") reportType: String,
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
        @Query("yearMonth") yearMonth: String? = null,
        @Query("customerId") customerId: String? = null,
        @Query("invoiceId") invoiceId: String? = null,
    ): Response<ResponseBody>
}
