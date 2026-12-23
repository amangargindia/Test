package app.focusproject

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import app.focusproject.data.Tx
import app.focusproject.life.DayFacts
import app.focusproject.life.LifeDay
import app.focusproject.life.LifeLogic
import app.focusproject.life.LifeReport
import app.focusproject.notes.Attachments
import app.focusproject.notes.Recordings
import app.focusproject.notes.Shrink
import app.focusproject.notes.WavWriter
import app.focusproject.ui.life.pdfFile
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * What only a real Android can do: its photo, sound and film codecs, and the PDF writer of its WebView. Run it on a
 * connected phone or emulator with ./gradlew connectedDebugAndroidTest. It works on files of its own and removes them.
 */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val app: FocusApp get() = ApplicationProvider.getApplicationContext()
    private val mine = mutableListOf<File>()
    private fun attached(name: String) = File(Attachments.dir(app), name).also { mine += it }
    @After fun tidy() { mine.forEach { it.delete() } }

    @Test fun aPhotoGetsSmaller(): Unit = runBlocking {
        val f = attached("device-test.jpg"); val r = Random(1); val w = 1600; val h = 1200
        // Coarse noise under a gradient: about what a photo weighs.
        val coarse = IntArray(200 * 150) { r.nextInt(70) }; val px = IntArray(w * h) { i -> val x = i % w; val y = i / w; val n = coarse[y / 8 * 200 + x / 8] + r.nextInt(24); Color.rgb((x * 160 / w + n) and 255, (y * 160 / h + n) and 255, 90 + n) }
        val b = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 96, it) }
        val s = Shrink.picture(app, Attachments.SCHEME + f.name, 800, 70)
        assertTrue("$s", s.after < s.before / 3); assertEquals(s.after, f.length()); assertEquals(800 to 600, Shrink.pictureSize(f)); say("photo $s")
        val now = Attachments.load(app, Attachments.SCHEME + f.name, 800)!!; assertTrue("the left is still bluer than the right is", Color.red(now.getPixel(780, 300)) > Color.red(now.getPixel(20, 300)) + 60)
    }

    @Test fun aRecordingBecomesAacAndCanStillBeHeard(): Unit = runBlocking {
        val f = attached("device-test.wav"); tone(f, 6)
        val before = f.length(); val m = Shrink.sound(f, 32).also { mine += it }
        assertEquals("m4a", m.extension); assertTrue("the WAV is gone", !f.exists()); assertTrue("$before to ${m.length()}", m.length() < before / 4); assertTrue("${Recordings.length(m)} ms", Recordings.length(m) in 5_500..6_600); say("sound $before to ${m.length()}")
        // Whisper gets the same tone back: 440 Hz crosses zero 880 times a second.
        val x = Shrink.samples(m); assertTrue("${x.size} samples", x.size in 88_000..105_000)
        val mid = x.copyOfRange(32_000, 48_000); val crossings = (1 until mid.size).count { (mid[it - 1] < 0) != (mid[it] < 0) }
        assertTrue("$crossings crossings", crossings in 860..900); assertTrue("loud enough: ${mid.max()}", mid.max() > 0.3f)
    }

    @Test fun aVideoGetsSmallerAndKeepsItsSound(): Unit = runBlocking {
        val f = attached("device-test.mp4"); film(f, 640, 480, 30, 10, 4_000_000)
        val was = Shrink.clip(f); say("film $was"); assertEquals(480, was.short)
        val s = Shrink.video(app, Attachments.SCHEME + f.name, 240); val now = Shrink.clip(f)
        say("film $s, now $now"); assertEquals(240, now.short); assertEquals(320, maxOf(now.width, now.height)); assertTrue("$s", s.after < s.before / 2); assertTrue("${was.ms} to ${now.ms} ms", kotlin.math.abs(was.ms - now.ms) < 500)
        assertEquals("a picture and a sound track", setOf("video", "audio"), tracks(f)); assertTrue(File(f.parentFile, f.name + ".smaller").exists().not())
    }

    @Test fun aReportBecomesAPdfOfA4Pages(): Unit = runBlocking {
        val today = LifeLogic.today(); val (from, to) = LifeReport.range("MONTH", today)
        val items = listOf(LifeItem(id = "w", kind = LifeKind.WALLET, title = "Cash", amount = 9000.0), LifeItem(id = "c", kind = LifeKind.CATEGORY, title = "Food", tag = Tx.EXPENSE), LifeItem(id = "t", kind = LifeKind.TRACKER, title = "Water", tag = "COUNT", amount = 8.0, amount2 = 1.0)) +
            (from..to).flatMap { d -> listOf(LifeItem(kind = LifeKind.JOURNAL, day = d, amount = (1 + d % 5).toDouble(), body = "A walk by the river, then two hours on the hard chapter. ".repeat(4)), LifeItem(kind = LifeKind.TRACK, ref = "t", day = d, amount = (3 + d % 6).toDouble())) }
        val tx = (from..to).map { MoneyTx(kind = Tx.EXPENSE, walletId = "w", categoryId = "c", amount = 100.0 + it % 90, day = it, note = "Lunch") }
        val facts = (from..to).map { DayFacts(it, LifeDay.build(items, tx.filter { t -> t.day == it }, it), focusMin = 60 + it % 120, sessions = 2) }
        val pdf = pdfFile(app, LifeReport.html("MONTH", LifeReport.label("MONTH", today), facts, facts, items, tx, null, { null }), "device-test", 600_000)
        assertNotNull("the PDF was written", pdf); mine += pdf!!; say("pdf ${pdf.length()} bytes")
        PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertTrue("${r.pageCount} pages", r.pageCount in 2..12); say("pdf ${r.pageCount} pages")
            for (i in 0 until r.pageCount) r.openPage(i).use { p ->
                assertTrue("A4, not ${p.width} by ${p.height}", p.width in 590..600 && p.height in 838..846)
                val b = Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }; p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                val ink = (0 until b.height step 6).sumOf { y -> (0 until b.width step 6).count { x -> b.getPixel(x, y).let { Color.red(it) + Color.green(it) + Color.blue(it) } < 600 } }
                assertTrue("page ${i + 1} has something on it: $ink", ink > 40)
                app.getExternalFilesDir(null)?.let { d -> File(d, "device-report-${i + 1}.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
            }
        }
    }

    private fun say(s: String) { android.util.Log.i("DeviceTest", s) }
    private fun tone(f: File, seconds: Int) = WavWriter(f).run { val s = ShortArray(16_000 * seconds) { (sin(2 * PI * 440 * it / 16_000) * 16_000).toInt().toShort() }; write(s, s.size); close() }
    private fun tracks(f: File): Set<String> = MediaExtractor().run { setDataSource(f.path); (0 until trackCount).map { getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.substringBefore('/') }.toSet().also { release() } }

    /** A film of noise that moves, with a tone under it, made by this phone's own encoders. */
    private suspend fun film(to: File, w: Int, h: Int, frames: Int, fps: Int, rate: Int) {
        val wav = attached("device-film.wav"); tone(wav, frames / fps); val sound = Shrink.sound(wav, 48).also { mine += it }
        val video = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC); val m = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); val ex = MediaExtractor().apply { setDataSource(sound.path); selectTrack(0) }
        video.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible); setInteger(MediaFormat.KEY_BIT_RATE, rate); setInteger(MediaFormat.KEY_FRAME_RATE, fps); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); video.start()
        val grain = Random(3); val noise = ByteArray(w * h * 2) { (90 + it % w / 8 + grain.nextInt(40)).toByte() }; val info = MediaCodec.BufferInfo(); var i = 0; var track = -1
        while (true) {
            if (i <= frames) video.dequeueInputBuffer(10_000).let { b -> if (b >= 0) {
                val at = i * 1_000_000L / fps
                if (i == frames) video.queueInputBuffer(b, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM) else {
                    val img = video.getInputImage(b)!!
                    img.planes.forEachIndexed { k, p -> val pw = if (k == 0) w else w / 2; val ph = if (k == 0) h else h / 2; val row = ByteArray(pw)
                        for (y in 0 until ph) { System.arraycopy(noise, y * pw + i * 37, row, 0, pw); if (p.pixelStride == 1) { p.buffer.position(y * p.rowStride); p.buffer.put(row) } else for (x in 0 until pw) p.buffer.put(y * p.rowStride + x * p.pixelStride, (100 + row[x] / 8).toByte()) } }
                    video.queueInputBuffer(b, 0, w * h * 3 / 2, at, 0)
                }
                i++
            } }
            val o = video.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = m.addTrack(video.outputFormat); val a = m.addTrack(ex.getTrackFormat(0)); m.start()
                val buf = ByteBuffer.allocate(64_000); val one = MediaCodec.BufferInfo()
                while (true) { val n = ex.readSampleData(buf, 0); if (n < 0) break; one.set(0, n, ex.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME); m.writeSampleData(a, buf, one); ex.advance() }
            }
            if (o >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) m.writeSampleData(track, video.getOutputBuffer(o)!!, info)
                video.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        video.stop(); video.release(); m.stop(); m.release(); ex.release()
    }
}
