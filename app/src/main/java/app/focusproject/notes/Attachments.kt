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
 * Pictures, videos and files in notes and in Life. Each is copied into the app's own storage (pictures in the size chosen
 * in Settings) and the text refers to it as `![picture](att:<name>.jpg)`, so notes stay plain Markdown.
 */
object Attachments {
    const val SCHEME = "att:"
    fun dir(context: Context) = File(context.filesDir, "attachments").apply { mkdirs() }

    /** The file an `att:` address points at, or null for anything else. */
    fun file(context: Context, src: String): File? =
        if (src.startsWith(SCHEME)) File(dir(context), src.removePrefix(SCHEME).substringAfterLast('/')).takeIf { it.isFile } else null

    /** Copies a picture the user chose; returns its `att:` address. */
    suspend fun importImage(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val p = (context.applicationContext as? FocusApp)?.prefs
        val side = p?.photoSide ?: 1600; val mime = context.contentResolver.getType(uri).orEmpty()
        // Kept as it is: the very file, unless it is of a kind that older phones cannot show.
        val kind = when (mime) { "image/jpeg" -> "jpg"; "image/png" -> "png"; "image/webp" -> "webp"; else -> null }
        if (side <= 0 && kind != null) return@withContext SCHEME + copy(context, uri, kind)
        val bitmap = decode(context, uri, if (side <= 0) 8000 else side) ?: error("The picture could not be read")
        val name = UUID.randomUUID().toString() + ".jpg"
        try { whole(File(dir(context), name)) { bitmap.compress(Bitmap.CompressFormat.JPEG, if (side <= 0) 95 else p?.photoQuality ?: 82, it) } } finally { bitmap.recycle() }
        SCHEME + name
    }

    /** A new file for a camera app to write to, never the last one again: that may still be being read. What is older than a day is cleared away. */
    fun forCamera(context: Context, ext: String = "jpg"): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }; val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { if (now - it.lastModified() > 86_400_000L) it.delete() }
        return File(dir, "shot-$now.$ext")
    }

    private fun copy(context: Context, uri: Uri, ext: String): String {
        val name = UUID.randomUUID().toString() + "." + ext
        copy(context, uri, File(dir(context), name)); return name
    }

    /** Copies a file from another app in. */
    internal fun copy(context: Context, uri: Uri, to: File) {
        (context.contentResolver.openInputStream(uri) ?: error("The file could not be read")).use { input -> whole(to) { input.copyTo(it, 1 shl 16); true } }
    }

    /**
     * Writes a new file in full or not at all. On a phone without room half a picture would otherwise stay, and look saved:
     * Android says so only by [write] being false.
     */
    internal fun whole(f: File, write: (java.io.OutputStream) -> Boolean) {
        var done = false
        try { f.outputStream().use { done = write(it) }; check(done) { "There is not enough free space on this phone" } } catch (e: Throwable) { f.delete(); throw e }
    }

    /** A photo or video that was brought in: its address, and when it was taken if it says so. */
    data class Taken(val src: String, val at: Long?)

    /** Copies a photo or a video in. A video can be shown at once; if it is bigger than the size in Settings it is made smaller behind it. */
    suspend fun importMedia(context: Context, uri: Uri): Taken = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty()
        if (!mime.startsWith("video/")) return@withContext Taken(importImage(context, uri), takenAt(context, uri))
        val size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: 0L
        check(dir(context).usableSpace > size + 150_000_000L) { "There is not enough free space for this video" }
        val src = SCHEME + copy(context, uri, when { "3gp" in mime -> "3gp"; "webm" in mime -> "webm"; "quicktime" in mime -> "mov"; "matroska" in mime -> "mkv"; else -> "mp4" })
        val at = runCatching { val r = android.media.MediaMetadataRetriever(); try { r.setDataSource(file(context, src)!!.path); filmed(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DATE)) } finally { r.release() } }.getOrNull()
        (context.applicationContext as? FocusApp)?.let { Shrink.later(it, src) }
        Taken(src, at)
    }

    private fun takenAt(context: Context, uri: Uri): Long? = runCatching { context.contentResolver.openInputStream(uri)?.use { i -> android.media.ExifInterface(i).let { it.getAttribute("DateTimeOriginal") ?: it.getAttribute("DateTime") } }?.let { shot(it) } }.getOrNull()
    /** "2026:12:22 18:04:11", in the time of the phone that took it. */
    internal fun shot(s: String): Long? = runCatching { java.time.LocalDateTime.parse(s.trim().take(19), java.time.format.DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")).takeIf { it.year in 1990..2100 }?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli() }.getOrNull()
    /** "20261222T180411.000Z", in world time. */
    internal fun filmed(s: String?): Long? = runCatching { java.time.LocalDateTime.parse(s!!.trim().take(15), java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")).takeIf { it.year in 1990..2100 }?.toInstant(java.time.ZoneOffset.UTC)?.toEpochMilli() }.getOrNull()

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
        val name = copy(context, uri, "html")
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
            mime.startsWith("video/") -> Imported(importMedia(context, uri).src, shown, false)
            app.focusproject.ui.HtmlViewerActivity.isHtml(display, mime) -> importPage(context, uri).let { Imported(it.first, it.second, false) }
            else -> {
                val ext = display.substringAfterLast('.', "").take(8).filter { it.isLetterOrDigit() }.lowercase()
                    .ifBlank { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin" }
                Imported(SCHEME + copy(context, uri, ext), shown, false)
            }
        }
    }

    /** The Markdown line a note uses for an attached file. */
    fun markdown(i: Imported) = if (i.image) "![${i.name}](${i.src})" else "[${i.name}](${i.src})"

    private fun decode(context: Context, uri: Uri, maxSide: Int): Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
        // ImageDecoder turns the picture the right way up from its camera data, and can shrink while decoding.
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                val w = info.size.width; val h = info.size.height
                val scale = minOf(1.0, maxSide.toDouble() / maxOf(w, h))
                d.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }.getOrNull()
    } else {
        // Through a copy of its own, so its camera data can be read as well as its picture.
        val f = File.createTempFile("pic", null, context.cacheDir)
        try { context.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }; decode(f, maxSide, exact = true) } finally { f.delete() }
    }

    /** How far a picture has to be turned to stand upright, from what the camera wrote in it. */
    fun turn(f: File): Int = if (f.extension.lowercase() !in setOf("jpg", "jpeg", "heic", "webp", "tmp")) 0 else
        when (runCatching { android.media.ExifInterface(f.path).getAttributeInt("Orientation", 1) }.getOrDefault(1)) { 3 -> 180; 6 -> 90; 8 -> 270; else -> 0 }

    /** A picture file upright, at most [maxSide] pixels ([exact]) or at least that and less than twice as much. */
    fun decode(f: File, maxSide: Int, exact: Boolean = false): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        val long = maxOf(bounds.outWidth, bounds.outHeight); if (long <= 0) return null
        var sample = 1
        while (long / (sample * 2) >= maxSide) sample *= 2
        val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = turn(f); val k = if (exact && maxOf(b.width, b.height) > maxSide) maxSide.toFloat() / maxOf(b.width, b.height) else 1f
        if (turn == 0 && k == 1f) return b
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { if (k != 1f) postScale(k, k); if (turn != 0) postRotate(turn.toFloat()) }, true).also { if (it != b) b.recycle() }
    }

    /** Loads a picture for showing, shrunk to about [maxSide] pixels. */
    fun load(context: Context, src: String, maxSide: Int = 1200): Bitmap? = file(context, src)?.let { decode(it, maxSide) }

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
 * the recording is still there to play or to write out again. Later it is made smaller, as an M4A
 * file of the same name (see [Shrink]).
 */
object Recordings {
    fun dir(context: Context, noteId: String) = File(File(context.filesDir, "recordings"), noteId.replace(Regex("[^A-Za-z0-9_-]"), "_"))

    fun newFile(context: Context, noteId: String): File {
        val d = dir(context, noteId).apply { mkdirs() }
        return File(d, SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".wav")
    }

    private val kinds = setOf("wav", "m4a")

    fun list(context: Context, noteId: String): List<File> =
        dir(context, noteId).listFiles { f -> f.isFile && f.extension in kinds && f.length() > 44 }.orEmpty().sortedByDescending { it.name }

    /** The recording called [name] of a note or a day, whether it is still a WAV file or already a smaller one. */
    fun find(context: Context, noteId: String, name: String): File? {
        val stem = name.substringAfterLast('/').substringBeforeLast('.')
        return kinds.firstNotNullOfOrNull { File(dir(context, noteId), "$stem.$it").takeIf { f -> f.isFile } }
    }

    /** Moves the recordings of one day to another. Returns the names that had to change, without their endings. */
    fun move(context: Context, from: String, to: String): Map<String, String> {
        val files = list(context, from); if (files.isEmpty()) return emptyMap()
        val d = dir(context, to).apply { mkdirs() }; val renamed = mutableMapOf<String, String>()
        files.forEach { f ->
            var stem = f.nameWithoutExtension; var n = 2
            while (find(context, to, "$stem.x") != null) stem = "${f.nameWithoutExtension}-${n++}"
            if (f.renameTo(File(d, "$stem.${f.extension}")) && stem != f.nameWithoutExtension) renamed[f.nameWithoutExtension] = stem
        }
        return renamed
    }

    private val lengths = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Milliseconds of sound in a recording. */
    fun length(f: File): Long = if (f.extension == "wav") ((f.length() - 44) / 32).coerceAtLeast(0) else lengths.getOrPut(f.path + f.length()) {
        val r = android.media.MediaMetadataRetriever()
        try { r.setDataSource(f.path); r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } catch (_: Throwable) { 0L } finally { r.release() }
    }

    /** Seconds of sound in a recording. */
    fun seconds(f: File): Int = (length(f) / 1000).toInt()

    /** Reads a recording as 16 kHz mono samples from -1 to 1. */
    fun read(f: File): FloatArray {
        if (f.extension != "wav") return Shrink.samples(f)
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
