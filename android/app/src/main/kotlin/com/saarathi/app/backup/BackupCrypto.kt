package com.saarathi.app.backup

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-locked envelope for backup files. Pure JVM code so it is unit-tested off the phone.
 *
 * Layout: "SRTHBK" magic (6) · format version (1) · PBKDF2 iterations (4, big-endian) · salt (16) · IV (12) ·
 * AES-256-GCM ciphertext with its 16-byte tag. The key is PBKDF2-HMAC-SHA256 of the password. The header is bound
 * to the ciphertext as associated data, so changing any byte of the file makes decryption fail.
 */
object BackupCrypto {
    private val MAGIC = "SRTHBK".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1
    const val ITERATIONS = 210_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val HEADER_LEN = 6 + 1 + 4 + SALT_LEN + IV_LEN
    const val MIN_PASSWORD = 6

    class WrongPasswordException : Exception("Wrong password, or the backup file is damaged.")
    class NotABackupException : Exception("This is not a Saarathi backup file.")

    fun encrypt(plain: ByteArray, password: CharArray, iterations: Int = ITERATIONS, random: SecureRandom = SecureRandom()): ByteArray {
        require(password.size >= MIN_PASSWORD) { "Password must be at least $MIN_PASSWORD characters." }
        val salt = ByteArray(SALT_LEN).also(random::nextBytes)
        val iv = ByteArray(IV_LEN).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER_LEN).put(MAGIC).put(VERSION).putInt(iterations).put(salt).put(iv).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    fun isBackup(bytes: ByteArray): Boolean =
        bytes.size > HEADER_LEN && bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    fun decrypt(bytes: ByteArray, password: CharArray): ByteArray {
        if (!isBackup(bytes)) throw NotABackupException()
        val buf = ByteBuffer.wrap(bytes)
        buf.position(MAGIC.size)
        val version = buf.get()
        if (version != VERSION) throw NotABackupException()
        val iterations = buf.int
        if (iterations !in 10_000..5_000_000) throw NotABackupException()
        val salt = ByteArray(SALT_LEN).also { buf.get(it) }
        val iv = ByteArray(IV_LEN).also { buf.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
        cipher.updateAAD(bytes, 0, HEADER_LEN)
        return try {
            cipher.doFinal(bytes, HEADER_LEN, bytes.size - HEADER_LEN)
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
