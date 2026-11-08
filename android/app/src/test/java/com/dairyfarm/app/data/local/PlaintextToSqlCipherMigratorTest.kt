package com.dairyfarm.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Header detection does not need the SQLCipher native library.
 * Full export migration is verified on-device (see Phase 7 report).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaintextToSqlCipherMigratorTest {

    @Test
    fun inspect_missingFile() {
        val f = File.createTempFile("missing", ".db")
        assertTrue(f.delete())
        assertEquals(
            PlaintextToSqlCipherMigrator.State.MISSING,
            PlaintextToSqlCipherMigrator.inspect(f),
        )
    }

    @Test
    fun inspect_plaintextHeader() {
        val f = File.createTempFile("plain", ".db")
        f.writeBytes("SQLite format 3\u0000".toByteArray(StandardCharsets.UTF_8) + ByteArray(64))
        assertEquals(
            PlaintextToSqlCipherMigrator.State.PLAINTEXT,
            PlaintextToSqlCipherMigrator.inspect(f),
        )
        f.delete()
    }

    @Test
    fun inspect_nonPlaintextHeaderTreatedAsEncrypted() {
        val f = File.createTempFile("enc", ".db")
        f.writeBytes(ByteArray(64) { 0xA5.toByte() })
        assertEquals(
            PlaintextToSqlCipherMigrator.State.ENCRYPTED_OR_UNKNOWN,
            PlaintextToSqlCipherMigrator.inspect(f),
        )
        f.delete()
    }
}
