package com.notebelle.core.data.backup

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VgBackupCryptoTest {

    @Test
    fun multiChunkRoundTripPreservesPayloadAndAuthenticatesEof() {
        val payload = ByteArray(VgBackupCrypto.CHUNK_SIZE * 3 + 12345)
        Random(42L).nextBytes(payload)

        val cipherBuf = ByteArrayOutputStream()
        VgBackupCrypto.openEncryptOutputStream(cipherBuf, "s3cret!Pass").use { enc ->
            enc.write(payload)
        }
        val cipherBytes = cipherBuf.toByteArray()

        val probe = BufferedInputStream(ByteArrayInputStream(cipherBytes))
        assertTrue(VgBackupCrypto.isEncrypted(probe))
        assertFalse(VgBackupCrypto.isZipStream(probe))

        val plainOut = ByteArrayOutputStream()
        VgBackupCrypto.openDecryptInputStream(probe, "s3cret!Pass").use { dec ->
            dec.copyTo(plainOut)
            dec.verifyTrailingEof()
        }
        assertArrayEquals(payload, plainOut.toByteArray())
    }

    @Test
    fun wrongPasswordFailsImmediatelyOnChunkZero() {
        val cipherBuf = ByteArrayOutputStream()
        VgBackupCrypto.openEncryptOutputStream(cipherBuf, "correct-horse").use { enc ->
            enc.write("hello vgnotes backup".toByteArray())
        }
        try {
            VgBackupCrypto.openDecryptInputStream(ByteArrayInputStream(cipherBuf.toByteArray()), "wrong-horse").use {
                it.readBytes()
            }
            fail("Expected WrongBackupPasswordException")
        } catch (_: WrongBackupPasswordException) {
            // Expected
        }
    }

    @Test
    fun truncatedArchiveFailsEofVerification() {
        val payload = ByteArray(VgBackupCrypto.CHUNK_SIZE + 500) { (it % 251).toByte() }
        val cipherBuf = ByteArrayOutputStream()
        VgBackupCrypto.openEncryptOutputStream(cipherBuf, "myPass").use { enc ->
            enc.write(payload)
        }
        val full = cipherBuf.toByteArray()
        // Rimuove gli ultimi 8 byte (sentinella EOF)
        val truncated = full.copyOf(full.size - 8)
        try {
            VgBackupCrypto.openDecryptInputStream(ByteArrayInputStream(truncated), "myPass").use { dec ->
                dec.readBytes()
                dec.verifyTrailingEof()
            }
            fail("Expected CorruptedBackupException on truncated archive")
        } catch (_: CorruptedBackupException) {
            // Expected
        }
    }

    @Test
    fun tamperedCiphertextFailsGcmTagCheck() {
        val payload = ByteArray(VgBackupCrypto.CHUNK_SIZE * 2 + 100) { (it * 7 % 255).toByte() }
        val cipherBuf = ByteArrayOutputStream()
        VgBackupCrypto.openEncryptOutputStream(cipherBuf, "tamperTest").use { enc ->
            enc.write(payload)
        }
        val tampered = cipherBuf.toByteArray()
        // Altera un byte nel secondo blocco cifrato
        tampered[VgBackupCrypto.CHUNK_SIZE + 100] = (tampered[VgBackupCrypto.CHUNK_SIZE + 100].toInt() xor 0xFF).toByte()
        try {
            VgBackupCrypto.openDecryptInputStream(ByteArrayInputStream(tampered), "tamperTest").use { dec ->
                dec.readBytes()
                dec.verifyTrailingEof()
            }
            fail("Expected CorruptedBackupException on tampered ciphertext")
        } catch (_: CorruptedBackupException) {
            // Expected
        }
    }
}
