package app.rusreader.data

import java.io.File

/** Files of the Russian project. A file is replaced whole, so a crash never leaves half of one. */
class Box(val root: File) {
    /** What only this phone has: the outbox, the shelf, every story, grammar and notes. Focus's backup copies this folder. */
    val keep = File(root, "keep")
    /** The cloud's documents as they came; they can always be fetched again. */
    val cloud = File(root, "cloud")
    val stories = File(keep, "stories")

    fun write(f: File, text: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.outputStream().use { o -> o.write(text.toByteArray()); o.fd.sync() }
        if (!tmp.renameTo(f)) { f.delete(); check(tmp.renameTo(f)) { "could not replace ${f.name}" } }
    }
    fun read(f: File): String? = if (f.isFile) runCatching { f.readText() }.getOrNull()?.takeIf { it.isNotBlank() } else null
    /** A file that cannot be read is put aside, never thrown away. */
    fun aside(f: File) { runCatching { f.renameTo(File(f.path + ".bad-" + System.currentTimeMillis())) } }

    fun story(id: String) = File(stories, id.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("") + ".json")
}
