package app.focusproject.notes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.focusproject.data.FocusDao
import app.focusproject.data.LinkPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * Fetches the title, description and image of links written in notes (Open Graph tags).
 * Only links the user wrote are fetched, only when a note is shown, and results are cached.
 */
class LinkPreviews(private val context: Context, private val dao: FocusDao) {
    private val imageDir = File(context.cacheDir, "link-images").apply { mkdirs() }
    private val locks = HashMap<String, Mutex>()
    /** When an address could not be reached. */
    private val missed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Pictures of the last pages looked at, 12 MB of them at most. */
    private val memory = object : android.util.LruCache<String, Bitmap>(12_000) { override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount / 1024 }
    fun clear() = memory.evictAll()

    private fun lockFor(url: String) = synchronized(locks) { locks.getOrPut(url) { Mutex() } }

    suspend fun preview(url: String): LinkPreview? = withContext(Dispatchers.IO) {
        lockFor(url).withLock {
            val cached = dao.linkPreview(url); val good = cached?.takeUnless { it.failed }; val now = System.currentTimeMillis()
            val week = 7L * 24 * 3600 * 1000
            if (cached != null && now - cached.fetchedAt < (if (cached.failed) week / 7 else week)) return@withLock good
            if (now - (missed[url] ?: 0L) < 10 * 60_000L) return@withLock good
            val got = runCatching { fetch(url) }
            got.getOrNull()?.let { dao.upsertLinkPreview(it); return@withLock it }
            // Without a connection the page is not to blame, so it is asked again soon; and what was found before is kept.
            if (good != null || got.exceptionOrNull() is java.io.IOException) missed[url] = now else dao.upsertLinkPreview(LinkPreview(url, failed = true))
            good
        }
    }

    suspend fun image(url: String): Bitmap? = withContext(Dispatchers.IO) {
        memory.get(url)?.let { return@withContext it }
        val f = File(imageDir, sha(url))
        runCatching {
            if (!f.exists() || f.length() == 0L) {
                val c = open(url)
                c.inputStream.use { input -> f.outputStream().use { out -> copyLimited(input, out, 4_000_000) } }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 900) sample *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()?.also { memory.put(url, it) }
    }

    private fun open(url: String): HttpURLConnection {
        var current = URL(url)
        repeat(5) {
            val c = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 8000; instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) FocusApp/1.0 LinkPreview")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,image/*;q=0.8,*/*;q=0.5")
            }
            if (c.responseCode in 300..399) {
                val loc = c.getHeaderField("Location") ?: return c
                c.disconnect()
                current = URL(current, loc)
            } else return c
        }
        error("Too many redirects")
    }

    /** The words of a page, for a summary of it: its paragraphs without menus, scripts and markup. Null when there is little to read. */
    suspend fun article(url: String, limit: Int = 12_000): String? = withContext(Dispatchers.IO) { runCatching {
        val c = open(url); if (c.responseCode !in 200..299 || c.contentType?.contains("html") == false) return@runCatching null
        words(c.inputStream.use { input -> java.io.ByteArrayOutputStream().also { copyLimited(input, it, 2_000_000) }.toByteArray() }.decodeToString(), limit)
    }.getOrNull() }

    internal fun words(html: String, limit: Int = 12_000): String? {
        val bare = html.replace(Regex("(?is)<(script|style|nav|header|footer|aside|form|noscript|svg)\\b.*?</\\1>"), " ").replace(Regex("(?s)<!--.*?-->"), " ")
        val parts = Regex("(?is)<(p|h[1-3]|li|blockquote)\\b[^>]*>(.*?)</\\1>").findAll(bare).map { decode(it.groupValues[2].replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ").trim() }.filter { it.length > 30 }.distinct()
        return parts.joinToString("\n").take(limit).takeIf { it.length > 200 }
    }

    private fun fetch(url: String): LinkPreview {
        val c = open(url)
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        val type = c.contentType ?: ""
        val host = c.url.host.removePrefix("www.")
        if (type.startsWith("image/")) return LinkPreview(url, title = url.substringAfterLast('/'), siteName = host, imageUrl = url)
        val bytes = c.inputStream.use { input -> java.io.ByteArrayOutputStream().also { copyLimited(input, it, 600_000) }.toByteArray() }
        val charset = Regex("charset=([\\w-]+)").find(type)?.groupValues?.get(1) ?: "UTF-8"
        val html = runCatching { String(bytes, charset(charset)) }.getOrElse { String(bytes) }
        fun meta(vararg names: String): String? = names.firstNotNullOfOrNull { n ->
            val a = Regex("<meta[^>]+(?:property|name)\\s*=\\s*[\"']$n[\"'][^>]*content\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE).find(html)
            val b = Regex("<meta[^>]+content\\s*=\\s*[\"']([^\"']*)[\"'][^>]*(?:property|name)\\s*=\\s*[\"']$n[\"']", RegexOption.IGNORE_CASE).find(html)
            (a ?: b)?.groupValues?.get(1)?.let(::decode)?.takeIf { it.isNotBlank() }
        }
        val title = meta("og:title", "twitter:title")
            ?: Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.let(::decode)?.trim()
        val image = meta("og:image", "og:image:url", "twitter:image")?.let { runCatching { URI(c.url.toString()).resolve(it).toString() }.getOrNull() }
        return LinkPreview(
            url = url, title = title?.take(200), description = meta("og:description", "description", "twitter:description")?.take(300),
            siteName = meta("og:site_name") ?: host, imageUrl = image,
        )
    }

    private fun copyLimited(input: java.io.InputStream, out: java.io.OutputStream, limit: Int) {
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < limit) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n); total += n
        }
    }

    private fun decode(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
