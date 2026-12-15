package com.notebelle.core.data.backup

import com.notebelle.core.model.l10nText
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongBackupPasswordException(message: String = "Password errata") : IOException(message)
class CorruptedBackupException(message: String) : IOException(message)

/**
 * Cifratura e decifratura streaming a chunk (64 KB) con AES-256-GCM e derivazione chiave
 * PBKDF2-HMAC-SHA256 (120.000 iterazioni) per gli archivi `.vgbackup`.
 *
 * Formato binario:
 * - Magic: 4 byte `"VGBK"`
 * - Versione: 1 byte (`1`)
 * - Flags: 1 byte (`0`)
 * - Riservato: 2 byte (`0, 0`)
 * - Iterazioni PBKDF2: 4 byte big-endian (`120_000`)
 * - Salt: 16 byte casuali
 * - Base Nonce: 12 byte casuali
 * - Sequenza di frame cifrati: `[plainLen: Int32 BE][ciphertext + 16 byte tag GCM]`
 * - Frame sentinella EOF autenticato: `[0: Int32 BE][16 byte tag GCM con AAD "VGBK1END" + chunkCount]`
 */
object VgBackupCrypto {
    private val MAGIC = byteArrayOf('V'.code.toByte(), 'G'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    private const val FORMAT_VERSION: Byte = 1
    private const val PBKDF2_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    internal const val CHUNK_SIZE = 64 * 1024

    private val AAD_CHUNK_PREFIX = "VGBK1".toByteArray(Charsets.US_ASCII)
    private val AAD_EOF_PREFIX = "VGBK1END".toByteArray(Charsets.US_ASCII)

    /** Verifica senza consumare byte se lo stream inizia con l'header cifrato `VGBK`. */
    fun isEncrypted(input: BufferedInputStream): Boolean {
        input.mark(8)
        val head = ByteArray(4)
        var offset = 0
        while (offset < 4) {
            val n = input.read(head, offset, 4 - offset)
            if (n <= 0) break
            offset += n
        }
        input.reset()
        return offset == 4 && head.contentEquals(MAGIC)
    }

    /** Verifica senza consumare byte se lo stream inizia con la signature ZIP standard `PK`. */
    fun isZipStream(input: BufferedInputStream): Boolean {
        input.mark(8)
        val head = ByteArray(4)
        var offset = 0
        while (offset < 4) {
            val n = input.read(head, offset, 4 - offset)
            if (n <= 0) break
            offset += n
        }
        input.reset()
        return offset >= 2 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
    }

    fun openEncryptOutputStream(cipherOut: OutputStream, password: String): OutputStream =
        VgBackupEncryptOutputStream(cipherOut, password)

    fun openDecryptInputStream(cipherIn: InputStream, password: String): VgBackupDecryptInputStream =
        VgBackupDecryptInputStream(cipherIn, password)

    internal fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    internal fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val nonce = baseNonce.copyOf()
        for (i in 0 until 8) {
            val shift = (7 - i) * 8
            val idxByte = ((chunkIndex ushr shift) and 0xFFL).toInt()
            nonce[4 + i] = (nonce[4 + i].toInt() xor idxByte).toByte()
        }
        return nonce
    }

    internal fun buildAad(prefix: ByteArray, indexOrCount: Long): ByteArray {
        val buf = ByteBuffer.allocate(prefix.size + 8)
        buf.put(prefix)
        buf.putLong(indexOrCount)
        return buf.array()
    }

    internal class VgBackupEncryptOutputStream(
        rawOut: OutputStream,
        password: String,
    ) : OutputStream() {
        private val dataOut = DataOutputStream(rawOut)
        private val key: SecretKeySpec
        private val baseNonce: ByteArray
        private val buffer = ByteArray(CHUNK_SIZE)
        private var bufPos = 0
        private var chunkIndex = 0L
        private var closed = false

        init {
            val rng = SecureRandom()
            val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
            baseNonce = ByteArray(NONCE_BYTES).also { rng.nextBytes(it) }
            key = deriveKey(password, salt, PBKDF2_ITERATIONS)

            dataOut.write(MAGIC)
            dataOut.writeByte(FORMAT_VERSION.toInt())
            dataOut.writeByte(0) // flags
            dataOut.writeShort(0) // reserved
            dataOut.writeInt(PBKDF2_ITERATIONS)
            dataOut.write(salt)
            dataOut.write(baseNonce)
        }

        override fun write(b: Int) {
            if (closed) throw IOException("Stream già chiuso")
            buffer[bufPos++] = b.toByte()
            if (bufPos == CHUNK_SIZE) flushChunk()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (closed) throw IOException("Stream già chiuso")
            var offset = off
            var remaining = len
            while (remaining > 0) {
                val space = CHUNK_SIZE - bufPos
                val toCopy = minOf(space, remaining)
                System.arraycopy(b, offset, buffer, bufPos, toCopy)
                bufPos += toCopy
                offset += toCopy
                remaining -= toCopy
                if (bufPos == CHUNK_SIZE) flushChunk()
            }
        }

        private fun flushChunk() {
            if (bufPos <= 0) return
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                key,
                GCMParameterSpec(GCM_TAG_BITS, deriveChunkNonce(baseNonce, chunkIndex)),
            )
            cipher.updateAAD(buildAad(AAD_CHUNK_PREFIX, chunkIndex))
            val encrypted = cipher.doFinal(buffer, 0, bufPos)
            dataOut.writeInt(bufPos)
            dataOut.write(encrypted)
            bufPos = 0
            chunkIndex++
        }

        override fun flush() {
            if (!closed) {
                dataOut.flush()
            }
        }

        override fun close() {
            if (closed) return
            closed = true
            try {
                if (bufPos > 0) flushChunk()
                // Sentinella EOF autenticata con il numero esatto di chunk scritti
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.ENCRYPT_MODE,
                    key,
                    GCMParameterSpec(GCM_TAG_BITS, deriveChunkNonce(baseNonce, chunkIndex)),
                )
                cipher.updateAAD(buildAad(AAD_EOF_PREFIX, chunkIndex))
                val eofTag = cipher.doFinal(ByteArray(0))
                dataOut.writeInt(0)
                dataOut.write(eofTag)
                dataOut.flush()
            } finally {
                dataOut.close()
            }
        }
    }

    class VgBackupDecryptInputStream(
        rawIn: InputStream,
        password: String,
    ) : InputStream() {
        private val dataIn = DataInputStream(rawIn)
        private val key: SecretKeySpec
        private val baseNonce: ByteArray
        private var chunkIndex = 0L
        private var currentPlain: ByteArray = ByteArray(0)
        private var currentPos = 0
        private var eofVerified = false

        init {
            val magic = ByteArray(4)
            try {
                dataIn.readFully(magic)
            } catch (_: EOFException) {
                throw CorruptedBackupException(l10nText("Archivio .vgbackup troncato o non valido.", "Truncated or invalid .vgbackup archive."))
            }
            if (!magic.contentEquals(MAGIC)) {
                throw CorruptedBackupException(l10nText("Intestazione .vgbackup non riconosciuta.", "Unrecognized .vgbackup header."))
            }
            val version = dataIn.readByte()
            if (version != FORMAT_VERSION) {
                throw CorruptedBackupException(l10nText("Versione cifratura non supportata ($version).", "Unsupported encryption version ($version)."))
            }
            dataIn.readByte() // flags
            dataIn.readShort() // reserved
            val iterations = dataIn.readInt()
            if (iterations !in 10_000..2_000_000) {
                throw CorruptedBackupException(l10nText("Parametri cifratura non validi.", "Invalid encryption parameters."))
            }
            val salt = ByteArray(SALT_BYTES)
            baseNonce = ByteArray(NONCE_BYTES)
            dataIn.readFully(salt)
            dataIn.readFully(baseNonce)
            key = deriveKey(password, salt, iterations)

            // Valida subito il primo chunk (o EOF se vuoto) così una password errata
            // fallisce istantaneamente prima ancora di leggere lo ZIP.
            loadNextChunk()
        }

        private fun loadNextChunk() {
            if (eofVerified) return
            val plainLen = try {
                dataIn.readInt()
            } catch (_: EOFException) {
                throw CorruptedBackupException(l10nText("Archivio cifrato troncato prima della fine.", "Encrypted archive truncated before end."))
            }
            if (plainLen < 0 || plainLen > CHUNK_SIZE * 4) {
                throw CorruptedBackupException(l10nText("Dimensione blocco non valida ($plainLen).", "Invalid block size ($plainLen)."))
            }
            if (plainLen == 0) {
                val eofTag = ByteArray(GCM_TAG_BYTES)
                try {
                    dataIn.readFully(eofTag)
                } catch (_: EOFException) {
                    throw CorruptedBackupException("Tag finale dell'archivio cifrato mancante.")
                }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    key,
                    GCMParameterSpec(GCM_TAG_BITS, deriveChunkNonce(baseNonce, chunkIndex)),
                )
                cipher.updateAAD(buildAad(AAD_EOF_PREFIX, chunkIndex))
                try {
                    cipher.doFinal(eofTag)
                } catch (_: AEADBadTagException) {
                    if (chunkIndex == 0L) throw WrongBackupPasswordException()
                    throw CorruptedBackupException("Verifica integrità finale fallita.")
                }
                eofVerified = true
                currentPlain = ByteArray(0)
                currentPos = 0
                return
            }

            val cipherBytes = ByteArray(plainLen + GCM_TAG_BYTES)
            try {
                dataIn.readFully(cipherBytes)
            } catch (_: EOFException) {
                throw CorruptedBackupException("Archivio cifrato incompleto al blocco $chunkIndex.")
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(GCM_TAG_BITS, deriveChunkNonce(baseNonce, chunkIndex)),
            )
            cipher.updateAAD(buildAad(AAD_CHUNK_PREFIX, chunkIndex))
            val decrypted = try {
                cipher.doFinal(cipherBytes)
            } catch (_: AEADBadTagException) {
                if (chunkIndex == 0L) throw WrongBackupPasswordException()
                throw CorruptedBackupException("Archivio cifrato danneggiato al blocco $chunkIndex.")
            }
            currentPlain = decrypted
            currentPos = 0
            chunkIndex++
        }

        override fun read(): Int {
            while (currentPos >= currentPlain.size) {
                if (eofVerified) return -1
                loadNextChunk()
            }
            return currentPlain[currentPos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (currentPos >= currentPlain.size) {
                if (eofVerified) return -1
                loadNextChunk()
            }
            val available = currentPlain.size - currentPos
            val toRead = minOf(available, len)
            System.arraycopy(currentPlain, currentPos, b, off, toRead)
            currentPos += toRead
            return toRead
        }

        /**
         * Drena eventuali byte residui fino alla sentinella EOF autenticata,
         * garantendo che l'intero file cifrato non sia stato troncato o alterato.
         */
        fun verifyTrailingEof() {
            val sink = ByteArray(8192)
            while (!eofVerified) {
                if (read(sink) < 0) break
            }
            if (!eofVerified) {
                throw CorruptedBackupException("Verifica EOF archivio cifrato non completata.")
            }
        }

        override fun close() {
            dataIn.close()
        }
    }
}
