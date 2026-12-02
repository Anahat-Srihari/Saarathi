package com.saarathi.app.backup

import com.saarathi.app.data.prefs.LanguageStyle
import com.saarathi.app.data.prefs.ThemeKey
import com.saarathi.app.data.prefs.UserSettings
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {
    // fewer iterations keep the test fast; the format stores the count, so decrypt follows it
    private val fast = 20_000
    private val data = "Krishna, I feel lost. — कर्मण्येवाधिकारस्ते".toByteArray() + ByteArray(5000) { it.toByte() }

    @Test fun roundTrip() {
        val sealed = BackupCrypto.encrypt(data, "secret123".toCharArray(), fast)
        assertTrue(BackupCrypto.isBackup(sealed))
        assertArrayEquals(data, BackupCrypto.decrypt(sealed, "secret123".toCharArray()))
    }

    @Test fun contentIsNotReadable() {
        val sealed = BackupCrypto.encrypt(data, "secret123".toCharArray(), fast)
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("Krishna"))
    }

    @Test fun sameInputGivesDifferentFiles() {
        val a = BackupCrypto.encrypt(data, "secret123".toCharArray(), fast)
        val b = BackupCrypto.encrypt(data, "secret123".toCharArray(), fast)
        assertFalse(a.contentEquals(b))
    }

    @Test(expected = BackupCrypto.WrongPasswordException::class)
    fun wrongPasswordFails() {
        val sealed = BackupCrypto.encrypt(data, "secret123".toCharArray(), fast)
        BackupCrypto.decrypt(sealed, "secret124".toCharArray())
    }

    @Test(expected = BackupCrypto.WrongPasswordException::class)
    fun changedByteFails() {
        val sealed = BackupCrypto.encrypt(data, "secret123".toCharArray(), fast)
        sealed[sealed.size - 100] = (sealed[sealed.size - 100] + 1).toByte()
        BackupCrypto.decrypt(sealed, "secret123".toCharArray())
    }

    @Test(expected = BackupCrypto.WrongPasswordException::class)
    fun changedHeaderFails() {
        val sealed = BackupCrypto.encrypt(data, "secret123".toCharArray(), fast)
        sealed[20] = (sealed[20] + 1).toByte() // inside the salt
        BackupCrypto.decrypt(sealed, "secret123".toCharArray())
    }

    @Test(expected = BackupCrypto.NotABackupException::class)
    fun otherFileIsRejected() {
        BackupCrypto.decrypt("%PDF-1.6 not a backup at all, just some other file".toByteArray(), "secret123".toCharArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun shortPasswordIsRefused() {
        BackupCrypto.encrypt(data, "abc".toCharArray(), fast)
    }

    @Test fun settingsSurviveRoundTrip() {
        val mine = UserSettings(onboardingDone = true, theme = ThemeKey.KURUKSHETRA, language = LanguageStyle.ENGLISH, dailyWisdomEnabled = true, dailyWisdomHour = 8, userName = "Vats", modelFileName = "x.gguf", threads = 2)
        val fresh = UserSettings()
        val restored = BackupManager.applySettings(fresh, BackupManager.settingsToJson(mine))
        assertEquals(ThemeKey.KURUKSHETRA, restored.theme)
        assertEquals(LanguageStyle.ENGLISH, restored.language)
        assertEquals(8, restored.dailyWisdomHour)
        assertEquals("Vats", restored.userName)
        assertTrue(restored.onboardingDone && restored.dailyWisdomEnabled)
        // phone-specific settings are not carried over
        assertEquals("", restored.modelFileName)
        assertEquals(0, restored.threads)
    }
}
