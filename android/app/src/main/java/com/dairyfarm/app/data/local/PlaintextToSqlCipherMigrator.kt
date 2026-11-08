package com.dairyfarm.app.data.local

import android.util.Log
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets

/**
 * Non-destructive plaintext SQLite → SQLCipher migration using [sqlcipher_export].
 *
 * Safety contract:
 * - Never deletes the original DB until an encrypted copy opens and passes a smoke check.
 * - On failure, restores the plaintext file and leaves sidecars cleaned up.
 * - Does not use Room's destructive fallback.
 *
 * [passphraseUtf8] must be the same UTF-8 bytes passed to [SupportOpenHelperFactory]
 * (typically Base64 of a random 32-byte secret — avoid quote characters).
 */
object PlaintextToSqlCipherMigrator {
    private const val TAG = "SqlCipherMigrate"
    private val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray(StandardCharsets.UTF_8)

    enum class State {
        MISSING,
        PLAINTEXT,
        ENCRYPTED_OR_UNKNOWN,
    }

    fun inspect(file: File): State {
        if (!file.exists() || file.length() < 16L) return State.MISSING
        val header = ByteArray(16)
        FileInputStream(file).use { input ->
            val read = input.read(header)
            if (read < 16) return State.ENCRYPTED_OR_UNKNOWN
        }
        return if (header.contentEquals(SQLITE_HEADER)) State.PLAINTEXT else State.ENCRYPTED_OR_UNKNOWN
    }

    fun migrateIfPlaintext(dbFile: File, passphraseUtf8: ByteArray): MigrationResult {
        ensureNativeLoaded()
        when (inspect(dbFile)) {
            State.MISSING -> return MigrationResult.SkippedMissing
            State.ENCRYPTED_OR_UNKNOWN -> return MigrationResult.AlreadyEncrypted
            State.PLAINTEXT -> Unit
        }

        val passphrase = String(passphraseUtf8, StandardCharsets.UTF_8)
        require(passphrase.isNotEmpty()) { "Empty passphrase" }
        require('\'' !in passphrase && '"' !in passphrase) {
            "Passphrase must not contain quotes"
        }

        deleteSidecars(dbFile)
        val parent = dbFile.parentFile ?: return MigrationResult.Failed("No parent directory")
        val tmp = File(parent, dbFile.name + ".enc.tmp")
        val backup = File(parent, dbFile.name + ".pre_sqlcipher")
        if (tmp.exists() && !tmp.delete()) {
            return MigrationResult.Failed("Could not clear temp encrypted file")
        }
        if (backup.exists() && !backup.delete()) {
            return MigrationResult.Failed("Could not clear prior backup file")
        }

        var plaintextDb: SQLiteDatabase? = null
        try {
            // Empty passphrase opens existing plaintext files for sqlcipher_export.
            plaintextDb = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                "",
                null,
                SQLiteDatabase.OPEN_READWRITE,
                null,
                null,
            )
            plaintextDb.rawExecSQL("PRAGMA wal_checkpoint(FULL);")
            // Create empty target so ATTACH can open the path on all Android/SQLCipher builds.
            if (!tmp.createNewFile() && !tmp.exists()) {
                return MigrationResult.Failed("Could not create temp encrypted file")
            }
            val escapedPath = tmp.absolutePath.replace("'", "''")
            plaintextDb.rawExecSQL(
                "ATTACH DATABASE '$escapedPath' AS encrypted KEY '$passphrase';",
            )
            plaintextDb.rawExecSQL("SELECT sqlcipher_export('encrypted');")
            plaintextDb.rawExecSQL("DETACH DATABASE encrypted;")
            plaintextDb.close()
            plaintextDb = null

            if (!tmp.exists() || tmp.length() < 16L) {
                tmp.delete()
                return MigrationResult.Failed("Encrypted export produced empty file")
            }
            if (inspect(tmp) == State.PLAINTEXT) {
                tmp.delete()
                return MigrationResult.Failed("Export still looks plaintext")
            }

            val smoke = SQLiteDatabase.openDatabase(
                tmp.absolutePath,
                passphraseUtf8,
                null,
                SQLiteDatabase.OPEN_READONLY,
                null,
                null,
            )
            val cursor = smoke.rawQuery(
                "SELECT count(*) FROM sqlite_master WHERE type='table'",
                emptyArray(),
            )
            val tableCount = try {
                if (!cursor.moveToFirst()) 0 else cursor.getInt(0)
            } finally {
                cursor.close()
                smoke.close()
            }
            if (tableCount < 1) {
                tmp.delete()
                return MigrationResult.Failed("Encrypted DB has no tables")
            }

            if (!dbFile.renameTo(backup)) {
                tmp.delete()
                return MigrationResult.Failed("Could not rename plaintext to backup")
            }
            if (!tmp.renameTo(dbFile)) {
                if (!backup.renameTo(dbFile)) {
                    Log.e(TAG, "CRITICAL: failed to restore plaintext after rename failure")
                }
                tmp.delete()
                return MigrationResult.Failed("Could not move encrypted file into place")
            }

            deleteSidecars(dbFile)
            if (!backup.delete()) {
                Log.w(TAG, "Migration OK but plaintext backup retained: ${backup.name}")
            }
            Log.i(TAG, "Plaintext→SQLCipher migration succeeded ($tableCount tables)")
            return MigrationResult.Migrated(tableCount)
        } catch (e: Exception) {
            Log.e(TAG, "Migration failed; attempting rollback", e)
            runCatching { plaintextDb?.close() }
            tmp.delete()
            if (!dbFile.exists() && backup.exists()) {
                backup.renameTo(dbFile)
            }
            deleteSidecars(dbFile)
            return MigrationResult.Failed(e.message ?: "Migration exception")
        }
    }

    private fun deleteSidecars(dbFile: File) {
        File(dbFile.path + "-wal").delete()
        File(dbFile.path + "-shm").delete()
        File(dbFile.path + "-journal").delete()
    }

    @Volatile
    private var nativeLoaded = false

    fun ensureNativeLoaded() {
        if (!nativeLoaded) {
            synchronized(this) {
                if (!nativeLoaded) {
                    System.loadLibrary("sqlcipher")
                    nativeLoaded = true
                }
            }
        }
    }

    sealed class MigrationResult {
        data object SkippedMissing : MigrationResult()
        data object AlreadyEncrypted : MigrationResult()
        data class Migrated(val tableCount: Int) : MigrationResult()
        data class Failed(val reason: String) : MigrationResult()
    }
}
