package com.dairyfarm.app.data.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.domain.CustomerStatementLocal
import com.dairyfarm.app.domain.LocalStatementBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.ResponseBody

@Singleton
class ReportsRepository @Inject constructor(
    private val reportsApi: ReportsApi,
    private val authRepository: AuthRepository,
    private val dbManager: FarmDatabaseManager,
    @ApplicationContext private val context: Context,
) {
    private fun farmId(): String? = authRepository.session.value?.farm?.id

    fun canExportReports(): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get("reportsExport") == true
    }

    fun exportDir(farmId: String): File {
        // Farm-scoped private exports — never mix farms.
        return File(context.filesDir, "exports/$farmId").apply { mkdirs() }
    }

    suspend fun fetchStatementOnline(
        customerId: String,
        yearMonth: String?,
        fromDate: String?,
        toDate: String?,
    ): Map<String, Any?> = reportsApi.statement(customerId, yearMonth, fromDate, toDate)

    suspend fun localProvisionalStatement(
        customerId: String,
        fromDate: String,
        toDate: String,
    ): CustomerStatementLocal? {
        val fid = farmId() ?: return null
        val db = dbManager.dbForFarm(fid)
        val pending = db.syncOutboxDao().countPendingOrAttention() > 0
        return LocalStatementBuilder.build(
            farmName = authRepository.session.value?.farm?.name ?: "Farm",
            customer = db.customerDao().get(customerId) ?: return null,
            sales = db.milkSaleDao().listForCustomer(fid, customerId),
            payments = db.customerPaymentDao().listForCustomer(fid, customerId),
            fromDate = fromDate,
            toDate = toDate,
            provisional = pending,
        )
    }

    suspend fun createInvoice(milkSaleId: String): Map<String, Any?> =
        reportsApi.createInvoice(mapOf("milkSaleId" to milkSaleId))

    suspend fun downloadXlsx(
        reportType: String,
        fromDate: String?,
        toDate: String?,
        yearMonth: String?,
        customerId: String?,
    ): File {
        val fid = farmId() ?: error("Not signed in")
        val response = reportsApi.exportXlsx(reportType, fromDate, toDate, yearMonth, customerId)
        return saveResponse(fid, response.body(), response.headers()["Content-Disposition"], "xlsx")
    }

    suspend fun downloadPdf(
        reportType: String,
        fromDate: String?,
        toDate: String?,
        yearMonth: String?,
        customerId: String?,
        invoiceId: String?,
    ): File {
        val fid = farmId() ?: error("Not signed in")
        val response = reportsApi.exportPdf(
            reportType,
            fromDate,
            toDate,
            yearMonth,
            customerId,
            invoiceId,
        )
        return saveResponse(fid, response.body(), response.headers()["Content-Disposition"], "pdf")
    }

    suspend fun downloadInvoicePdf(invoiceId: String): File {
        val fid = farmId() ?: error("Not signed in")
        val response = reportsApi.invoicePdf(invoiceId)
        return saveResponse(fid, response.body(), response.headers()["Content-Disposition"], "pdf")
    }

    fun shareFile(file: File, mime: String): Intent {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun listExportHistory(): List<File> {
        val fid = farmId() ?: return emptyList()
        return exportDir(fid).listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    private fun saveResponse(
        farmId: String,
        body: ResponseBody?,
        contentDisposition: String?,
        fallbackExt: String,
    ): File {
        if (body == null) error("Empty export response — retry when online")
        val name = parseFilename(contentDisposition)
            ?: "DairyFarm_export_${System.currentTimeMillis()}.$fallbackExt"
        val safe = name.replace(Regex("[\\\\/]+"), "_")
        val dest = File(exportDir(farmId), safe)
        body.byteStream().use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        }
        return dest
    }

    private fun parseFilename(header: String?): String? {
        if (header == null) return null
        val match = Regex("filename=\"?([^\";]+)\"?").find(header)
        return match?.groupValues?.getOrNull(1)
    }
}
