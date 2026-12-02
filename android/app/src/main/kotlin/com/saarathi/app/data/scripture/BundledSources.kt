package com.saarathi.app.data.scripture

import android.content.Context
import com.saarathi.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The scripture PDFs and the As It Is edition pack packed into the personal build (assets/bundled/).
 *
 * Android's PdfRenderer needs a file it can seek from byte 0, and an asset inside the APK sits at an offset, so a PDF
 * is copied once to app storage the first time a page is opened. The edition pack is imported into scripture.db on
 * launch whenever the bundled copy differs from the one imported last.
 */
class BundledSources(private val context: Context) {

    enum class Book(val source: String, val asset: String, val label: String) {
        GITA_AS_IT_IS("gita", "bundled/gita_as_it_is.pdf", "Bhagavad-gītā As It Is"),
        GITA_SLOKAS("shlokas", "bundled/gita_slokas.pdf", "Gita Slokas"),
        MAHABHARATA("mahabharata", "bundled/mahabharata.pdf", "Mahabharata"),
    }

    val enabled: Boolean get() = BuildConfig.BUNDLED_SOURCES

    private val dir: File get() = File(context.filesDir, "scripture/pdf").apply { mkdirs() }
    private val copyLock = Mutex()

    fun book(source: String): Book? = Book.entries.firstOrNull { it.source == source }

    /** True when the PDF is already on disk, so opening it needs no "preparing" step. */
    fun isReady(book: Book): Boolean {
        val f = File(dir, File(book.asset).name)
        return f.exists() && f.length() == assetLength(book.asset)
    }

    /** Returns the PDF as a plain file, copying it out of the APK on first use. Null if it is not bundled. */
    suspend fun file(book: Book): File? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        copyLock.withLock {
            val target = File(dir, File(book.asset).name)
            val expected = assetLength(book.asset)
            if (expected <= 0) return@withLock null
            if (target.exists() && target.length() == expected) return@withLock target
            val part = File(dir, target.name + ".part")
            context.assets.open(book.asset).use { input -> part.outputStream().use { input.copyTo(it, 1 shl 20) } }
            if (part.length() != expected) { part.delete(); return@withLock null }
            target.delete()
            if (!part.renameTo(target)) { part.delete(); return@withLock null }
            target
        }
    }

    /** Imports the bundled edition pack if it has not been imported yet or the bundled copy changed. */
    suspend fun ensureEditionPack(scripture: ScriptureRepository): ScriptureDatabase.PackResult? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        val stampFile = File(context.filesDir, "scripture/bundled_pack.stamp")
        val stamp = "${BuildConfig.VERSION_CODE}:${assetLength(PACK_ASSET)}"
        val upToDate = stampFile.exists() && stampFile.readText() == stamp && scripture.status().editionVerses > 0
        if (upToDate) return@withContext null
        val json = context.assets.open(PACK_ASSET).bufferedReader().use { it.readText() }
        val result = scripture.importEditionPack(json)
        stampFile.parentFile?.mkdirs()
        stampFile.writeText(stamp)
        result
    }

    /** Length of an asset, or -1 if missing. Stored (uncompressed) assets report it without reading the file. */
    private fun assetLength(name: String): Long = runCatching {
        context.assets.openFd(name).use { it.length }
    }.recoverCatching {
        context.assets.open(name).use { s -> var n = 0L; val buf = ByteArray(1 shl 16); while (true) { val r = s.read(buf); if (r < 0) break; n += r }; n }
    }.getOrDefault(-1L)

    companion object {
        const val PACK_ASSET = "bundled/gita_as_it_is_pack.json"
    }
}
