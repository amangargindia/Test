package app.rusreader.data

import app.rusreader.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The real sync service over HTTPS. The key goes only into the header it was made for. */
class HttpCloud(private val key: String, private val base: String = URL_) : Cloud {
    private fun call(query: String, body: String? = null): Pair<Int, String> {
        val c = URL(base + query).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 20_000; c.readTimeout = 60_000; c.useCaches = false
            c.setRequestProperty("x-lexi-token", key); c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            code to ((if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty())
        } catch (t: Exception) { throw RrError.of(t) } finally { c.disconnect() }
    }
    private fun ok(query: String, body: String? = null): Pair<JsonObject, String> {
        val (code, text) = call(query, body)
        val o = parseObject(text)
        if (code !in 200..299) throw RrError.http(code, o?.get("error").str ?: text.take(200))
        return (o ?: throw RrError("RR-SYNC-BAD", text.take(200))) to text
    }

    override fun get(doc: String, since: String?): Cloud.Got {
        val (o, text) = ok("?doc=$doc" + (since?.let { "&since=" + URLEncoder.encode(it, "UTF-8") } ?: ""))
        return Cloud.Got(o["content"].obj, o["updatedAt"].str, o["unchanged"].bool == true, text)
    }

    override fun put(doc: String, content: JsonObject, base: String?): String? {
        val (code, text) = call("", jsonOf("doc" to doc, "content" to content, "baseUpdatedAt" to (base ?: JsonNull)).toString())
        val o = parseObject(text)
        if (code == 409) return null
        if (code !in 200..299) throw RrError.http(code, o?.get("error").str ?: text.take(200))
        return o?.get("updatedAt").str.orEmpty()
    }

    override fun refill(): Cloud.Asked = ok("", """{"doc":"refill"}""").first.let { Cloud.Asked(it["ok"].bool == true, it["running"].bool == true, it["status"].num?.toInt() ?: 0, it["message"].str.orEmpty()) }
    override fun job(after: String?): JsonObject = ok("?doc=jobstatus" + (after?.let { "&after=" + URLEncoder.encode(it, "UTF-8") } ?: "")).first
    override fun history(): JsonArray = ok("?doc=stories").first["content"].arr ?: JsonArray(emptyList())

    companion object {
        const val URL_ = "https://hwttvokywncjuohcwrcb.supabase.co/functions/v1/leximeter-sync"
        const val SITE = "https://amangargindia.github.io/RusReader/"
        const val VAULT = SITE + "kindle/rusreader.koplugin/rr_vault.lua"
        const val HANDBOOK = SITE + "kindle/rusreader.koplugin/about_rus_reader.html"

        /** A public page of the website; no key is sent. */
        fun page(url: String): String {
            val c = URL(url).openConnection() as HttpURLConnection
            return try {
                c.connectTimeout = 20_000; c.readTimeout = 60_000
                if (c.responseCode !in 200..299) throw RrError.http(c.responseCode)
                c.inputStream.bufferedReader().use { it.readText() }
            } catch (t: Exception) { throw RrError.of(t) } finally { c.disconnect() }
        }
    }
}
