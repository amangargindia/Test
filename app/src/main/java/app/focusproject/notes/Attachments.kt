package app.focusproject.notes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import app.focusproject.FocusApp
import app.focusproject.voice.Endpointer
import app.focusproject.voice.PhraseAudio
import app.focusproject.voice.VoiceConfig
import app.focusproject.voice.Hallucinations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Pictures in notes. Each picture is copied into the app's own storage (shrunk to at most 1600 pixels)
 * and the note refers to it as `![picture](att:<name>.jpg)`, so notes stay plain Markdown.
 */
object Attachments {
    const val SCHEME = "att:"
    private const val MAX_SIDE = 1600

    fun dir(context: Context) = File(context.filesDir, "attachments").apply { mkdirs() }

    /** The file an `att:` address points at, or null for anything else. */
    fun file(context: Context, src: String): File? =
        if (src.startsWith(SCHEME)) File(dir(context), src.removePrefix(SCHEME).substringAfterLast('/')).takeIf { it.isFile } else null

    /** Copies a picture the user chose; returns its `att:` address. */
    suspend fun importImage(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val bitmap = decode(context, uri) ?: error("The picture could not be read")
        val name = UUID.randomUUID().toString() + ".jpg"
        File(dir(context), name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bitmap.recycle()
        SCHEME + name
    }

    /**
     * Copies an HTML page the user chose (a saved Claude artifact, for example); returns its `att:`
     * address and a name to show. Pages run in the app's own viewer.
     */
    suspend fun importPage(context: Context, uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val display = runCatching {
            cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "page.html"
        val mime = cr.getType(uri)
        require(app.focusproject.ui.HtmlViewerActivity.isHtml(display, mime)) { "Choose an .html file" }
        val name = UUID.randomUUID().toString() + ".html"
        cr.openInputStream(uri)!!.use { input -> File(dir(context), name).outputStream().use { input.copyTo(it) } }
        SCHEME + name to display.substringBeforeLast('.').replace("[", "(").replace("]", ")").ifBlank { "Page" }
    }

    /** A file added to a note: its `att:` address, a name to show, and whether it is a picture. */
    data class Imported(val src: String, val name: String, val image: Boolean)

    /** Copies any shared or picked file in: pictures are shrunk, HTML pages and other files kept as they are. */
    suspend fun importAny(context: Context, uri: Uri): Imported = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val display = runCatching {
            cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        val mime = cr.getType(uri).orEmpty()
        val shown = display.substringBeforeLast('.').replace("[", "(").replace("]", ")").ifBlank { "File" }
        when {
            mime.startsWith("image/") && !mime.contains("svg") -> Imported(importImage(context, uri), shown, true)
            app.focusproject.ui.HtmlViewerActivity.isHtml(display, mime) -> importPage(context, uri).let { Imported(it.first, it.second, false) }
            else -> {
                val ext = display.substringAfterLast('.', "").take(8).filter { it.isLetterOrDigit() }.lowercase()
                    .ifBlank { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin" }
                val name = UUID.randomUUID().toString() + "." + ext
                cr.openInputStream(uri)!!.use { input -> File(dir(context), name).outputStream().use { input.copyTo(it) } }
                Imported(SCHEME + name, shown, false)
            }
        }
    }

    /** The Markdown line a note uses for an attached file. */
    fun markdown(i: Imported) = if (i.image) "![${i.name}](${i.src})" else "[${i.name}](${i.src})"

    private fun decode(context: Context, uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
        // ImageDecoder turns the picture the right way up from its camera data, and can shrink while decoding.
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                val w = info.size.width; val h = info.size.height
                val scale = minOf(1.0, MAX_SIDE.toDouble() / maxOf(w, h))
                d.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }

    /** Loads a picture for showing, shrunk to about [maxSide] pixels. */
    fun load(context: Context, src: String, maxSide: Int = 1200): Bitmap? {
        val f = file(context, src) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private val pictureLine = Regex("""^\s*!\[[^\]]*]\((att:[^)\s]+)\)\s*$""")

    /**
     * Splits text into its words and its pictures (lines that are only an `att:` picture), so a form can
     * show the text in a box and the pictures as thumbnails.
     */
    fun splitPictures(text: String): Pair<String, List<String>> {
        val pics = ArrayList<String>()
        val rest = text.lines().filter { l -> pictureLine.find(l)?.let { pics += it.groupValues[1]; false } ?: true }
        return rest.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim() to pics
    }

    /** The text with its pictures put back at the end. */
    fun joinPictures(text: String, pictures: List<String>): String =
        (listOf(text.trim()).filter { it.isNotBlank() } + pictures.map { "![picture]($it)" }).joinToString("\n\n")

    /** Addresses of every picture a note uses. */
    fun inText(text: String): List<String> = Regex("""!\[[^\]]*]\((att:[^)\s]+)\)""").findAll(text).map { it.groupValues[1] }.toList()
}

/**
 * Dictation keeps the sound as well as the text: every dictation in a note is also saved as a WAV
 * file, written as it goes, so if the phone stops, the app is closed or the text comes out wrong,
 * the recording is still there to play or to write out again.
 */
object Recordings {
    fun dir(context: Context, noteId: String) = File(File(context.filesDir, "recordings"), noteId.replace(Regex("[^A-Za-z0-9_-]"), "_"))

    fun newFile(context: Context, noteId: String): File {
        val d = dir(context, noteId).apply { mkdirs() }
        return File(d, SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".wav")
    }

    fun list(context: Context, noteId: String): List<File> =
        dir(context, noteId).listFiles { f -> f.isFile && f.name.endsWith(".wav") && f.length() > 44 }.orEmpty().sortedByDescending { it.name }

    /** Seconds of sound in a recording. */
    fun seconds(f: File): Int = ((f.length() - 44) / (2 * 16_000)).toInt().coerceAtLeast(0)

    /** Reads a recording (16 kHz mono 16-bit) as samples from -1 to 1. */
    fun read(f: File): FloatArray {
        val bytes = f.readBytes()
        val n = ((bytes.size - 44) / 2).coerceAtLeast(0)
        return FloatArray(n) { i ->
            val lo = bytes[44 + 2 * i].toInt() and 0xff
            val hi = bytes[45 + 2 * i].toInt()
            ((hi shl 8) or lo).toShort() / 32768f
        }
    }

    /**
     * Writes out a recording with Whisper, phrase by phrase, the same way live dictation does.
     * [onPhrase] gets each piece of text; [progress] goes from 0 to 1.
     */
    suspend fun transcribe(app: FocusApp, f: File, progress: (Float) -> Unit = {}, cfg: VoiceConfig = VoiceConfig.load(app.prefs),
                           onPhrase: (String) -> Unit) = withContext(Dispatchers.Default) {
        val audio = read(f)
        val ep = Endpointer(16_000, cfg.pauseMs, cfg.maxPhraseSeconds * 1000, cfg.sensitivityDb)
        val frame = 480
        var i = 0
        suspend fun write(phrase: FloatArray) {
            val t = app.whisper.transcribe(PhraseAudio.normalise(phrase), cfg)?.text.orEmpty()
            if (t.isNotBlank() && !Hallucinations.isJunk(t, phrase.size / 16L, cfg.prompt)) withContext(Dispatchers.Main) { onPhrase(t) }
        }
        while (i < audio.size) {
            val end = minOf(audio.size, i + frame)
            ep.feed(audio.copyOfRange(i, end))?.let { write(it) }
            i = end
            if (i % (frame * 100) == 0) withContext(Dispatchers.Main) { progress(i.toFloat() / audio.size) }
        }
        ep.flush()?.let { write(it) }
        withContext(Dispatchers.Main) { progress(1f) }
    }
}

/**
 * A WAV file written while recording. The header is brought up to date every couple of seconds, so
 * the file plays even if the app is killed before [close].
 */
class WavWriter(file: File, private val rate: Int = 16_000) {
    private val raf = RandomAccessFile(file, "rw").apply { setLength(0); write(ByteArray(44)) }
    private var bytes = 0L
    private var sinceHeader = 0L
    private val buf = ByteArray(4096)

    init { header() }

    fun write(samples: ShortArray, n: Int) {
        var i = 0
        while (i < n) {
            val chunk = minOf(n - i, buf.size / 2)
            for (k in 0 until chunk) { val s = samples[i + k].toInt(); buf[2 * k] = s.toByte(); buf[2 * k + 1] = (s shr 8).toByte() }
            raf.write(buf, 0, chunk * 2)
            i += chunk
        }
        bytes += n * 2L; sinceHeader += n * 2L
        if (sinceHeader >= rate * 2L * 2) { header(); sinceHeader = 0 }
    }

    fun close() { runCatching { header(); raf.close() } }

    private fun header() {
        val pos = raf.filePointer
        raf.seek(0)
        fun int(v: Long) { raf.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())) }
        fun short(v: Int) { raf.write(byteArrayOf(v.toByte(), (v shr 8).toByte())) }
        raf.write("RIFF".toByteArray()); int(36 + bytes); raf.write("WAVE".toByteArray())
        raf.write("fmt ".toByteArray()); int(16); short(1); short(1); int(rate.toLong()); int(rate * 2L); short(2); short(16)
        raf.write("data".toByteArray()); int(bytes)
        raf.seek(pos)
    }
}
