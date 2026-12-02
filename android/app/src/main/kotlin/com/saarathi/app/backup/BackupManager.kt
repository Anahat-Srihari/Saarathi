package com.saarathi.app.backup

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.saarathi.app.AppContainer
import com.saarathi.app.BuildConfig
import com.saarathi.app.data.prefs.ConversationStyle
import com.saarathi.app.data.prefs.LanguageStyle
import com.saarathi.app.data.prefs.ResponseLength
import com.saarathi.app.data.prefs.ThemeKey
import com.saarathi.app.data.prefs.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Saves everything personal (conversations, journal, Karma Steps, bookmarks, memories, Gita journey, settings) into one
 * password-locked file the user keeps wherever they like, and brings it back. Models and scripture are not included:
 * they are reinstalled from the app and the .gguf file.
 */
class BackupManager(private val container: AppContainer) {
    private val context: Context get() = container.appContext
    private val dbFile: File get() = context.getDatabasePath(DB_NAME)

    data class Summary(val conversations: Int, val messages: Int, val journal: Int, val createdAt: Long)

    suspend fun backup(target: Uri, password: CharArray): Summary = withContext(Dispatchers.IO) {
        // Fold the write-ahead log into the main file so one file holds everything.
        container.database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val dbBytes = dbFile.readBytes()
        val summary = countRows(dbFile).copy(createdAt = System.currentTimeMillis())
        val settings = container.settings.settings.first()
        val manifest = buildJsonObject {
            put("format", FORMAT)
            put("app_version", BuildConfig.VERSION_NAME)
            put("db_version", container.database.openHelper.readableDatabase.version)
            put("created_at", summary.createdAt)
            put("conversations", summary.conversations)
            put("messages", summary.messages)
            put("journal", summary.journal)
        }
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.entry("manifest.json", manifest.toString().toByteArray())
                z.entry("settings.json", settingsToJson(settings).toString().toByteArray())
                z.entry(DB_NAME, dbBytes)
            }
        }.toByteArray()
        val sealed = BackupCrypto.encrypt(zip, password)
        context.contentResolver.openOutputStream(target, "wt")!!.use { it.write(sealed) }
        // Read the file back and check it opens with the same password before telling the user it is safe.
        val check = context.contentResolver.openInputStream(target)!!.use { it.readBytes() }
        BackupCrypto.decrypt(check, password)
        summary
    }

    /** Checks the file and password and returns what is inside, without changing anything. */
    suspend fun inspect(source: Uri, password: CharArray): Summary = withContext(Dispatchers.IO) { open(source, password).summary }

    /**
     * Replaces all personal data with the backup's. The app must restart afterwards ([restartApp]) because the open
     * database connections still point at the old file.
     */
    suspend fun restore(source: Uri, password: CharArray): Summary = withContext(Dispatchers.IO) {
        val b = open(source, password)
        val staged = File(dbFile.parentFile, "$DB_NAME.restore")
        staged.writeBytes(b.db)
        // Make sure it really is our database before touching the current one.
        SQLiteDatabase.openDatabase(staged.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT COUNT(*) FROM messages", null).use { it.moveToFirst() }
        }
        container.settings.update { applySettings(it, b.settings) }
        container.database.close()
        for (suffix in listOf("", "-wal", "-shm", "-journal")) File(dbFile.path + suffix).delete()
        check(staged.renameTo(dbFile)) { "Could not put the restored data in place" }
        b.summary
    }

    fun restartApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
        context.startActivity(Intent.makeRestartActivityTask(intent.component))
        Runtime.getRuntime().exit(0)
    }

    private class Opened(val summary: Summary, val settings: JsonObject, val db: ByteArray)

    private fun open(source: Uri, password: CharArray): Opened {
        val bytes = context.contentResolver.openInputStream(source)!!.use { it.readBytes() }
        val zip = BackupCrypto.decrypt(bytes, password)
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                files[e.name] = z.readBytes()
            }
        }
        val manifest = Json.parseToJsonElement(String(files["manifest.json"] ?: throw BackupCrypto.NotABackupException())).jsonObject
        if (manifest["format"]?.jsonPrimitive?.content != FORMAT) throw BackupCrypto.NotABackupException()
        val dbVersion = manifest["db_version"]?.jsonPrimitive?.intOrNull ?: 0
        val current = container.database.openHelper.readableDatabase.version
        if (dbVersion > current) throw IllegalStateException("This backup was made by a newer version of Saarathi. Update the app first.")
        val summary = Summary(
            conversations = manifest["conversations"]?.jsonPrimitive?.intOrNull ?: 0,
            messages = manifest["messages"]?.jsonPrimitive?.intOrNull ?: 0,
            journal = manifest["journal"]?.jsonPrimitive?.intOrNull ?: 0,
            createdAt = manifest["created_at"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
        )
        val settings = files["settings.json"]?.let { Json.parseToJsonElement(String(it)).jsonObject } ?: JsonObject(emptyMap())
        return Opened(summary, settings, files[DB_NAME] ?: throw BackupCrypto.NotABackupException())
    }

    private fun countRows(file: File): Summary =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            fun count(table: String) = runCatching { db.rawQuery("SELECT COUNT(*) FROM $table", null).use { if (it.moveToFirst()) it.getInt(0) else 0 } }.getOrDefault(0)
            Summary(count("conversations"), count("messages"), count("journal_entries"), 0L)
        }

    private fun ZipOutputStream.entry(name: String, data: ByteArray) {
        putNextEntry(ZipEntry(name)); write(data); closeEntry()
    }

    companion object {
        const val DB_NAME = "saarathi.db"
        const val FORMAT = "saarathi-backup/1"
        const val FILE_EXTENSION = "saarathi"

        /** Personal preferences only. The model file, thread count and linked PDFs belong to the phone, not the person. */
        fun settingsToJson(s: UserSettings): JsonObject = buildJsonObject {
            put("onboarding_done", s.onboardingDone)
            put("theme", s.theme.name)
            put("text_scale", s.textScale)
            put("language", s.language.name)
            put("response_length", s.responseLength.name)
            put("conversation_style", s.conversationStyle.name)
            put("memory_enabled", s.memoryEnabled)
            put("daily_wisdom_enabled", s.dailyWisdomEnabled)
            put("daily_wisdom_hour", s.dailyWisdomHour)
            put("user_name", s.userName)
        }

        fun applySettings(current: UserSettings, j: JsonObject): UserSettings {
            fun str(k: String) = j[k]?.jsonPrimitive?.content
            fun bool(k: String) = j[k]?.jsonPrimitive?.booleanOrNull
            return current.copy(
                onboardingDone = bool("onboarding_done") ?: current.onboardingDone,
                theme = str("theme")?.let { runCatching { ThemeKey.valueOf(it) }.getOrNull() } ?: current.theme,
                textScale = j["text_scale"]?.jsonPrimitive?.floatOrNull ?: current.textScale,
                language = str("language")?.let { runCatching { LanguageStyle.valueOf(it) }.getOrNull() } ?: current.language,
                responseLength = str("response_length")?.let { runCatching { ResponseLength.valueOf(it) }.getOrNull() } ?: current.responseLength,
                conversationStyle = str("conversation_style")?.let { runCatching { ConversationStyle.valueOf(it) }.getOrNull() } ?: current.conversationStyle,
                memoryEnabled = bool("memory_enabled") ?: current.memoryEnabled,
                dailyWisdomEnabled = bool("daily_wisdom_enabled") ?: current.dailyWisdomEnabled,
                dailyWisdomHour = j["daily_wisdom_hour"]?.jsonPrimitive?.intOrNull ?: current.dailyWisdomHour,
                userName = str("user_name") ?: current.userName,
            )
        }
    }
}
