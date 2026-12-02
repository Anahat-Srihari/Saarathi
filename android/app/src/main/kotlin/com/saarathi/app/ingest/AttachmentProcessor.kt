package com.saarathi.app.ingest

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
data class Attachment(
    val kind: String,          // image | text
    val name: String,
    val extractedText: String,
    val truncated: Boolean,
    val note: String = "",      // e.g. "OCR found no text"
) {
    fun toJson(): String = Json.encodeToString(this)
    companion object { fun fromJson(s: String): Attachment? = runCatching { Json.decodeFromString<Attachment>(s) }.getOrNull() }
}

/**
 * Turns a user-picked file into text, entirely on the device:
 *  - images: ML Kit text recognition (Latin + Devanagari models bundled in the APK),
 *  - text files: read directly.
 * Personal attachments never enter the scripture database; they only ride along with one message.
 */
class AttachmentProcessor(private val context: Context) {
    private val maxChars = 9000

    suspend fun process(uri: Uri): Attachment = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri) ?: ""
        val name = displayName(uri)
        when {
            mime.startsWith("image/") -> ocrImage(uri, name)
            // PDF attachments were removed from the app; the picker no longer offers them
            mime == "application/pdf" || name.endsWith(".pdf", true) ->
                Attachment("text", name, "", false, "PDF files can't be attached. Take a screenshot of the page instead.")
            else -> readText(uri, name)
        }
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) return c.getString(0)
        }
        return uri.lastPathSegment ?: "attachment"
    }

    private suspend fun ocrImage(uri: Uri, name: String): Attachment {
        val image = InputImage.fromFilePath(context, uri)
        val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val devanagari = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        val latinResult = runCatching { recognize(latin, image) }.getOrNull()
        val devResult = runCatching { recognize(devanagari, image) }.getOrNull()
        latin.close(); devanagari.close()

        val chat = latinResult?.let { looksLikeChat(it, image.width) } ?: false
        val english = latinResult?.let { layoutText(it, image.width, chat) } ?: ""
        // The Devanagari model also reads English letters, so its output is used only for lines that really
        // contain Hindi; otherwise every English line would appear twice.
        val hindiLines = devResult?.textBlocks.orEmpty()
            .filter { b -> b.text.count { it in 'ऀ'..'ॿ' && it != '।' && it != '॥' } >= 3 }
            .map { it.text.replace('\n', ' ').trim() }
        val text = buildString {
            append(english)
            if (hindiLines.isNotEmpty()) { if (isNotEmpty()) append("\n"); append(hindiLines.joinToString("\n")) }
        }.trim()

        val note = when {
            text.isBlank() -> "No readable text was found in this image. Saarathi can only read text in images; it cannot see pictures."
            chat -> "Read as a chat: your messages (right side) are marked You. Visual details are not understood."
            else -> "Text was read from the image with on-device OCR; visual details are not understood."
        }
        return Attachment("image", name, text.take(maxChars), text.length > maxChars, note)
    }

    /** A chat screenshot has bubbles hugging the left edge and others starting well to the right. */
    private fun looksLikeChat(t: Text, width: Int): Boolean {
        if (width <= 0) return false
        val lefts = t.textBlocks.mapNotNull { it.boundingBox?.left?.toFloat()?.div(width) }
        return lefts.size >= 3 && lefts.count { it < 0.15f } >= 1 && lefts.count { it > 0.22f } >= 1
    }

    /**
     * For chat screenshots, writes the conversation as a script ("Rahul: …", "You: …"). Right-side bubbles are the
     * phone owner's; a short line at the very top is taken as the contact's name and used as the other speaker.
     * A small language model reads this far more reliably than left/right markers.
     */
    private fun layoutText(t: Text, width: Int, chat: Boolean): String {
        var blocks = t.textBlocks.filter { it.text.isNotBlank() }.sortedBy { it.boundingBox?.top ?: 0 }
        if (!chat) return blocks.joinToString("\n") { it.text }
        // The contact's name at the top is left out on purpose: the small model kept calling the user by it.
        val other = "Them"
        val first = blocks.firstOrNull()
        val firstText = first?.text?.trim().orEmpty()
        if (first != null && blocks.size > 2 && firstText.length <= 25 && firstText.split(' ').size <= 3 && !firstText.endsWith("?")) {
            blocks = blocks.drop(1)
        }
        return blocks.joinToString("\n") { b ->
            val left = (b.boundingBox?.left ?: 0).toFloat() / width
            val speaker = if (left > 0.22f) "You" else other
            "$speaker: ${b.text.replace('\n', ' ').trim()}"
        }
    }

    private suspend fun recognize(recognizer: TextRecognizer, image: InputImage): Text = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }


    private fun readText(uri: Uri, name: String): Attachment {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
        return Attachment("text", name, text.take(maxChars), text.length > maxChars)
    }
}
