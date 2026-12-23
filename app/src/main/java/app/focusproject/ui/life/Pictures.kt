package app.focusproject.ui.life

import androidx.compose.ui.graphics.compositeOver
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.LifeItem
import app.focusproject.life.LifeText
import app.focusproject.notes.Attachments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Pictures read from the app's files, kept while there is room: a page of photos scrolled back to is drawn at once,
 * and the memory they take has a fixed limit (an eighth of what the app may use, 48 MB at most).
 */
object PictureCache {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).coerceIn(4_096, 48_000).toInt()) { override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount / 1024 + 1 }
    // A fast scroll asks for dozens at once; three at a time keeps memory and the disk calm.
    private val gate = Semaphore(3)
    fun peek(src: String, side: Int): Bitmap? = cache.get("$src@$side")
    suspend fun load(context: Context, src: String, side: Int): Bitmap? = peek(src, side) ?: gate.withPermit { peek(src, side) ?: withContext(Dispatchers.IO) { runCatching { if (LifeText.isVideo(src)) frame(context, src, side) else Attachments.load(context, src, side) }.getOrNull() }?.also { cache.put("$src@$side", it) } }
    fun forget(src: String) { cache.snapshot().keys.filter { it.startsWith("$src@") }.forEach { cache.remove(it) } }
    fun clear() = cache.evictAll()

    /** The first moment of a video, as its picture. */
    private fun frame(context: Context, src: String, side: Int): Bitmap? {
        val f = Attachments.file(context, src) ?: return null
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(f.path); r.getFrameAtTime(0)?.let { b -> val k = side.toFloat() / maxOf(b.width, b.height); if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b } } finally { r.release() }
    }
}

@Composable
fun rememberPicture(src: String, side: Int): Bitmap? {
    val context = LocalContext.current
    val pic by produceState(if (src.isBlank()) null else PictureCache.peek(src, side), src, side) { value = if (src.isBlank()) null else PictureCache.load(context, src, side) }
    return pic
}

/** A round picture: the person's photo, or their first letter on a colour of their own. */
@Composable
fun Avatar(p: LifeItem, size: Int = 40) {
    val pic = rememberPicture(p.url, if (size > 90) 480 else 200)
    val c = Color(CalendarSync.taskColor(p.id)); val ground = c.copy(alpha = 0.25f).compositeOver(MaterialTheme.colorScheme.surface); val ink = remember(c, ground) { c.readableOn(ground) }
    Box(Modifier.size(size.dp).clip(CircleShape).background(c.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
        pic?.let { Image(it.asImageBitmap(), p.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text(p.title.trim().take(1).uppercase(), style = if (size > 60) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium, color = ink)
    }
}

/** A picture (or the first moment of a video) from the app's own files, filling its box. */
@Composable
fun Thumb(src: String, label: String, modifier: Modifier = Modifier, maxSide: Int = 480, onClick: () -> Unit = {}) {
    val pic = rememberPicture(src, maxSide)
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        pic?.let { Image(it.asImageBitmap(), label.ifBlank { "Photo" }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (LifeText.isVideo(src)) Icon(Icons.Outlined.PlayArrow, "Video", Modifier.size(36.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(4.dp), tint = Color.White)
    }
}
