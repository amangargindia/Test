package app.focusproject.notes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import app.focusproject.FocusApp
import app.focusproject.life.LifeText
import app.focusproject.power.WorkLog
import app.focusproject.ui.life.PictureCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Makes attached photos, videos and recordings smaller. The smaller copy is written beside the file and takes its place
 * only when it is whole, can be opened and really is smaller, so a phone that stops half way or a codec that fails never
 * costs the original. A photo or a video keeps its address; a recording keeps its name and goes from WAV to M4A.
 */
object Shrink {
    data class Result(val before: Long, val after: Long)

    /** What is being made smaller now: the address, and how far it is from 0 to 1. */
    val working = MutableStateFlow<Map<String, Float>>(emptyMap())
    // One at a time: a phone has few video encoders, and the rest of the app must stay smooth.
    private val one = Mutex()
    private const val HALF = ".smaller"

    private suspend fun <T> busy(key: String, work: suspend ((Float) -> Unit) -> T): T = one.withLock {
        working.update { it + (key to 0f) }
        try { work { p -> working.update { it + (key to p.coerceIn(0f, 1f)) } } } finally { working.update { it - key } }
    }

    /** Puts [half] in the place of [whole] if it is worth it. */
    private fun swap(half: File, whole: File, to: File = whole): Result {
        val before = whole.length(); val after = half.length()
        if (after <= 0 || after >= before * 0.97) { half.delete(); return Result(before, before) }
        check(half.renameTo(to)) { "The smaller copy could not be put in place" }
        if (to != whole) whole.delete()
        return Result(before, after)
    }

    // ---- photos ----

    /** Width and height, the right way up. */
    fun pictureSize(f: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        return if (Attachments.turn(f) % 180 != 0) o.outHeight to o.outWidth else o.outWidth to o.outHeight
    }

    private fun jpeg(f: File, side: Int, quality: Int): ByteArray {
        val b = Attachments.decode(f, if (side <= 0) Int.MAX_VALUE else side, exact = true) ?: error("The picture could not be read")
        val out = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 100), out); b.recycle()
        return out.toByteArray()
    }

    /** How big a photo would become, worked out by really making it. */
    suspend fun tryPicture(context: Context, src: String, side: Int, quality: Int): Long = withContext(Dispatchers.Default) { jpeg(Attachments.file(context, src) ?: error("The picture is gone"), side, quality).size.toLong() }

    suspend fun picture(context: Context, src: String, side: Int, quality: Int): Result = busy(src) { withContext(Dispatchers.IO) {
        val f = Attachments.file(context, src) ?: error("The picture is gone")
        val half = File(f.path + HALF).apply { writeBytes(jpeg(f, side, quality)) }
        swap(half, f)
    } }

    // ---- videos ----

    /** What a video is: its sides, length and data rate. */
    data class Clip(val width: Int, val height: Int, val ms: Long, val bytes: Long) { val short get() = minOf(width, height); val rate get() = if (ms <= 0) 0L else bytes * 8000 / ms }
    fun clip(f: File): Clip {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path); fun n(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
            val turned = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
            val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            return Clip(if (turned) h else w, if (turned) w else h, n(MediaMetadataRetriever.METADATA_KEY_DURATION), f.length())
        } finally { r.release() }
    }

    /** Bits a second that look good at this size: about 1 Mbit at 480, 2.2 at 720, 4.5 at 1080. */
    fun videoRate(side: Int): Int = when { side <= 480 -> 1_000_000; side <= 720 -> 2_200_000; side <= 1080 -> 4_500_000; else -> 8_000_000 }
    fun guessVideo(c: Clip, side: Int): Long = minOf(c.bytes, (videoRate(minOf(side, c.short)) + 128_000L) / 8 * c.ms / 1000)

    suspend fun video(context: Context, src: String, side: Int): Result = busy(src) { tell ->
        val f = Attachments.file(context, src) ?: error("The video is gone")
        val was = withContext(Dispatchers.IO) { clip(f) }
        check(f.parentFile!!.usableSpace > f.length() + 100_000_000L) { "There is not enough free space to make a smaller copy" }
        val half = File(f.path + HALF)
        try {
            transcode(context, f, half, side.takeIf { it in 1 until was.short }, videoRate(minOf(side, was.short)), tell)
            val now = withContext(Dispatchers.IO) { clip(half) }
            check(now.width > 0 && now.ms > was.ms - maxOf(1500, was.ms / 30)) { "The smaller copy is not whole" }
            withContext(Dispatchers.IO) { swap(half, f) }
        } catch (e: Throwable) { half.delete(); throw e }
    }

    private suspend fun transcode(context: Context, from: File, to: File, side: Int?, rate: Int, tell: (Float) -> Unit) = withContext(Dispatchers.Main) {
        coroutineScope {
            var watch: kotlinx.coroutines.Job? = null
            suspendCancellableCoroutine { c ->
                val t = Transformer.Builder(context.applicationContext).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(DefaultEncoderFactory.Builder(context.applicationContext).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(rate).build()).setEnableFallback(true).build())
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (c.isActive) c.resume(Unit) }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (c.isActive) c.resumeWithException(exportException) }
                    }).build()
                val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(from))).setEffects(Effects(emptyList(), listOfNotNull(side?.let { Presentation.createForShortSide(it) }))).build()
                // Phones film in HDR, which other players show washed out: the smaller copy is in ordinary colours.
                t.start(Composition.Builder(EditedMediaItemSequence.Builder(item).build()).setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build(), to.path)
                c.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { t.cancel() } }
                watch = launch { val p = ProgressHolder(); while (isActive) { delay(400); if (t.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) tell(p.progress / 100f) } }
            }
            watch?.cancel()
        }
    }

    // ---- recordings ----

    fun guessSound(seconds: Int, kbps: Int): Long = seconds * kbps * 125L + 3_000

    /** A WAV recording as AAC. Returns the file it is in from now on. */
    suspend fun sound(f: File, kbps: Int): File {
        if (kbps <= 0 || f.extension.lowercase() != "wav" || f.length() <= 44) return f
        return busy(f.path) { tell -> withContext(Dispatchers.Default) {
            val half = File(f.path + HALF); val to = File(f.parentFile, f.nameWithoutExtension + ".m4a")
            try {
                val secs = Recordings.seconds(f); encode(f, half, kbps, tell)
                check(Recordings.length(half) >= secs * 1000L - 700) { "The smaller copy is not whole" }
                if (swap(half, f, to).let { it.after < it.before }) to else f
            } catch (e: Throwable) { half.delete(); throw e }
        } }
    }

    private fun encode(wav: File, to: File, kbps: Int, tell: (Float) -> Unit) {
        val head = ByteArray(44); val rate: Int; val channels: Int
        wav.inputStream().buffered().use { input ->
            check(input.read(head) == 44) { "The recording could not be read" }
            val h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN); channels = h.getShort(22).toInt().coerceIn(1, 2); rate = h.getInt(24).coerceIn(8_000, 48_000)
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000); setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC); var muxer: MediaMuxer? = null
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
                muxer = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val info = MediaCodec.BufferInfo(); val total = (wav.length() - 44).coerceAtLeast(1); var done = 0L; var fed = false; var track = -1; val chunk = ByteArray(8_192)
                while (true) {
                    if (!fed) codec.dequeueInputBuffer(10_000).let { i -> if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!; val n = input.read(chunk, 0, minOf(chunk.size, buf.capacity()))
                        val at = done * 1_000_000 / (rate * 2L * channels)
                        if (n <= 0) { codec.queueInputBuffer(i, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { buf.clear(); buf.put(chunk, 0, n); codec.queueInputBuffer(i, 0, n, at, 0); done += n; tell(done.toFloat() / total) }
                    } }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                    if (o >= 0) {
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0 && track >= 0) codec.getOutputBuffer(o)!!.let { b -> b.position(info.offset); b.limit(info.offset + info.size); muxer.writeSampleData(track, b, info) }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
                muxer.stop()
            } finally { runCatching { codec.stop() }; codec.release(); runCatching { muxer?.release() } }
        }
    }

    /** The sound of any recording the phone can play, as 16 kHz mono samples from -1 to 1, for Whisper. */
    fun samples(f: File, rate: Int = 16_000): FloatArray {
        val ex = MediaExtractor(); var codec: MediaCodec? = null
        try {
            ex.setDataSource(f.path)
            val t = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: error("There is no sound in the file")
            val format = ex.getTrackFormat(t); ex.selectTrack(t)
            var hz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ch = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val dec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!); codec = dec
            dec.configure(format, null, null, 0); dec.start()
            var out = FloatArray(1 shl 16); var n = 0; val info = MediaCodec.BufferInfo(); var fed = false
            while (true) {
                if (!fed) dec.dequeueInputBuffer(10_000).let { i -> if (i >= 0) { val r = ex.readSampleData(dec.getInputBuffer(i)!!, 0)
                    if (r < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { dec.queueInputBuffer(i, 0, r, ex.sampleTime, 0); ex.advance() } } }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { hz = dec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = dec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
                if (o >= 0) {
                    val s = dec.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(ByteOrder.nativeOrder()).asShortBuffer(); val frames = s.remaining() / ch
                    if (n + frames > out.size) out = out.copyOf(maxOf(out.size * 2, n + frames))
                    repeat(frames) { var sum = 0f; repeat(ch) { sum += s.get() / 32768f }; out[n++] = sum / ch }
                    dec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return resample(out.copyOf(n), hz, rate)
        } finally { runCatching { codec?.stop() }; codec?.release(); ex.release() }
    }

    fun resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || x.isEmpty()) return x
        val k = from.toDouble() / to
        return FloatArray((x.size / k).toInt()) { i -> val p = i * k; val a = p.toInt().coerceAtMost(x.size - 1); val b = (a + 1).coerceAtMost(x.size - 1); val w = (p - a).toFloat(); x[a] * (1 - w) + x[b] * w }
    }

    // ---- by itself ----

    /** A video that was just attached: it can be used at once, and is made smaller behind it. Taken up again if the app is closed first. */
    fun later(app: FocusApp, src: String) {
        if (app.prefs.videoSide <= 0) return
        synchronized(this) { app.prefs.shrinkQueue = (app.prefs.shrinkQueue.lines() + src).filter { it.isNotBlank() }.distinct().joinToString("\n") }
        app.appScope.launch { goOn(app) }
    }

    private val queue = Mutex()
    /** Works through the videos that wait, and the new recordings. Returns whether anything was done. */
    suspend fun goOn(app: FocusApp): Boolean {
        if (!queue.tryLock()) return false
        var did = false
        try {
            while (true) {
                val src = app.prefs.shrinkQueue.lines().firstOrNull { it.isNotBlank() } ?: break
                val f = Attachments.file(app, src); val side = app.prefs.videoSide
                if (f != null && side > 0) try { val c = withContext(Dispatchers.IO) { clip(f) }; if (worth(c, side)) { video(app, src, side); did = true } } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("Shrink", "video", e) }
                synchronized(this) { app.prefs.shrinkQueue = app.prefs.shrinkQueue.lines().filter { it != src }.joinToString("\n") }
            }
            val from = app.prefs.shrinkFrom; val old = System.currentTimeMillis() - 10 * 60_000L
            if (from > 0 && app.prefs.audioRate > 0) wavs(app).filter { it.lastModified() in from until old }.forEach { f -> try { sound(f, app.prefs.audioRate); did = true } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("Shrink", "sound", e) } }
        } finally { queue.unlock() }
        return did
    }

    fun worth(c: Clip, side: Int) = c.short > side * 1.1 || c.rate > videoRate(minOf(side, c.short)) * 1.4
    private fun worth(f: File, side: Int): Boolean { val (w, h) = pictureSize(f); return w > 0 && f.length() > 60_000 && ((side > 0 && maxOf(w, h) > side * 1.1) || f.length() > w.toLong() * h * 0.5) }

    /** Recordings still as WAV whose words are already written down. */
    private fun wavs(app: FocusApp): List<File> = File(app.filesDir, "recordings").walkTopDown().filter { it.isFile && it.extension == "wav" && it.length() > 44 && !PendingTranscripts.isPending(it) }.toList()

    /** Everything that is attached, and what could be smaller with the sizes chosen in Settings. */
    data class Survey(val photos: Int, val photoBytes: Long, val videos: Int, val videoBytes: Long, val sounds: Int, val soundBytes: Long, val todo: List<File>)
    suspend fun survey(app: FocusApp): Survey = withContext(Dispatchers.IO) {
        val files = Attachments.dir(app).listFiles { f -> f.isFile && !f.name.endsWith(HALF) }.orEmpty().toList()
        val videos = files.filter { LifeText.isVideo(it.name) }; val photos = files.filter { it.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic") }
        val sounds = File(app.filesDir, "recordings").walkTopDown().filter { it.isFile && it.extension in setOf("wav", "m4a") }.toList(); val p = app.prefs
        Survey(photos.size, photos.sumOf { it.length() }, videos.size, videos.sumOf { it.length() }, sounds.size, sounds.sumOf { it.length() },
            photos.filter { p.photoSide > 0 && runCatching { worth(it, p.photoSide) }.getOrDefault(false) } + videos.filter { p.videoSide > 0 && runCatching { worth(clip(it), p.videoSide) }.getOrDefault(false) } + (if (p.audioRate > 0) wavs(app) else emptyList()))
    }

    /** Makes one of [Survey.todo] smaller with the sizes in Settings. */
    suspend fun one(app: FocusApp, f: File): Result {
        val before = f.length(); val src = Attachments.SCHEME + f.name
        return when {
            f.extension == "wav" -> Result(before, sound(f, app.prefs.audioRate).length())
            LifeText.isVideo(f.name) -> video(app, src, app.prefs.videoSide)
            else -> picture(app, src, app.prefs.photoSide, app.prefs.photoQuality)
        }.also { PictureCache.forget(src) }
    }

    /** How far "make everything smaller" is: how many are done, of how many, and the bytes won. */
    data class All(val done: Int, val of: Int, val saved: Long, val finished: Boolean = false)
    val all = MutableStateFlow<All?>(null)

    fun startAll(app: FocusApp) {
        all.value = All(0, 0, 0)
        androidx.work.WorkManager.getInstance(app).enqueueUniqueWork("shrink-all", androidx.work.ExistingWorkPolicy.KEEP, androidx.work.OneTimeWorkRequestBuilder<ShrinkWorker>().setConstraints(androidx.work.Constraints.Builder().setRequiresBatteryNotLow(true).build()).build())
    }
    fun stopAll(app: FocusApp) { androidx.work.WorkManager.getInstance(app).cancelUniqueWork("shrink-all"); all.value = null }

    /** Goes through what is attached until nothing is left, or [go] says to stop. One that cannot be made smaller is passed over. */
    suspend fun everything(app: FocusApp, go: () -> Boolean = { true }): All {
        val todo = survey(app).todo; var r = All(0, todo.size, 0); all.value = r
        for (f in todo) {
            if (!go()) return r
            val won = try { one(app, f).let { it.before - it.after } } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("Shrink", f.name, e); 0L }
            r = All(r.done + 1, todo.size, r.saved + won); all.value = r
        }
        return r.copy(finished = true).also { all.value = it }
    }

    /** What an earlier run left half done. */
    fun tidy(app: FocusApp) { (Attachments.dir(app).listFiles().orEmpty().toList() + File(app.filesDir, "recordings").walkTopDown().toList()).filter { it.isFile && it.name.endsWith(HALF) }.forEach { it.delete() } }
}

/** Makes everything attached smaller, in the background: the app can be left meanwhile. */
class ShrinkWorker(ctx: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp
        return app.workLog.time(WorkLog.SHRINK) { if (Shrink.everything(app) { !isStopped }.finished) Result.success() else Result.retry() }
    }
}
