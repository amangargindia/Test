package app.focusproject.life

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import app.focusproject.data.LifeItem
import app.focusproject.data.LifeKind
import app.focusproject.data.MoneyTx
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** CSV files for Google Sheets (open the shared file with Sheets), notes as Markdown files, and a zip of everything. */
object LifeExport {
    private fun csv(header: List<String>, rows: List<List<String>>) =
        (listOf(header) + rows).joinToString("\n") { r -> r.joinToString(",") { LifeLogic.csvEscape(it) } }

    private fun d(day: Long?) = day?.let { LocalDate.ofEpochDay(it).toString() } ?: ""

    fun moneyCsv(items: List<LifeItem>, tx: List<MoneyTx>): String {
        val cats = items.filter { it.kind == LifeKind.CATEGORY }.associateBy { it.id }
        val wallets = items.filter { it.kind == LifeKind.WALLET }.associateBy { it.id }
        return csv(listOf("date", "type", "amount", "wallet", "to_wallet", "category", "note", "person", "event"),
            tx.sortedBy { it.day }.map { listOf(d(it.day), it.kind, it.amount.toString(), wallets[it.walletId]?.title ?: "", wallets[it.toWalletId]?.title ?: "", LifeLogic.categoryPath(cats, it.categoryId), it.note, it.person, it.eventTag) })
    }

    fun journalCsv(items: List<LifeItem>) = csv(listOf("date", "title", "mood", "text"),
        items.filter { it.kind == LifeKind.JOURNAL }.sortedBy { it.day }.map { listOf(d(it.day), it.title, it.amount.toInt().toString(), it.body) })

    fun peopleCsv(items: List<LifeItem>) = csv(listOf("name", "birthday", "notes"), items.filter { it.kind == LifeKind.PERSON }.map { listOf(it.title, it.extra, it.body) })

    fun trackersCsv(items: List<LifeItem>): String {
        val trackers = items.filter { it.kind == LifeKind.TRACKER }.associateBy { it.id }
        return csv(listOf("date", "tracker", "value", "note"), items.filter { it.kind == LifeKind.TRACK }.sortedBy { it.day }.map { listOf(d(it.day), trackers[it.ref]?.title ?: it.title, it.amount.toString(), it.body) })
    }

    fun habitsCsv(items: List<LifeItem>): String {
        val habits = items.filter { it.kind == LifeKind.BADHABIT }.associateBy { it.id }
        return csv(listOf("habit", "status", "clean_since", "best_run_days", "slip_date", "trigger"),
            items.filter { it.kind == LifeKind.SLIP }.map { listOf(habits[it.ref]?.title ?: "", habits[it.ref]?.tag ?: "", d(habits[it.ref]?.day), (habits[it.ref]?.amount ?: 0.0).toInt().toString(), d(it.day), it.body) } +
                habits.values.filter { h -> items.none { it.kind == LifeKind.SLIP && it.ref == h.id } }.map { listOf(it.title, it.tag, d(it.day), it.amount.toInt().toString(), "", "") })
    }

    fun collectionsCsv(items: List<LifeItem>) = csv(listOf("type", "title", "link_or_source", "text", "tag"),
        items.filter { it.kind in listOf(LifeKind.FIND, LifeKind.QUOTE, LifeKind.BOOK, LifeKind.LISTITEM) }.map { listOf(it.kind, it.title, it.url.ifBlank { it.extra }, it.body, it.tag) })

    fun tasksCsv(items: List<LifeItem>) = csv(listOf("date", "task", "done", "repeat", "minutes"),
        items.filter { it.kind == LifeKind.TASK || it.kind == LifeKind.EVENT }.sortedBy { it.day }.map { listOf(d(it.day), it.title, it.flag.toString(), it.tag, it.amount.toInt().toString()) })

    fun all(items: List<LifeItem>, tx: List<MoneyTx>): Map<String, String> = mapOf(
        "money.csv" to moneyCsv(items, tx), "journal.csv" to journalCsv(items), "people.csv" to peopleCsv(items), "trackers.csv" to trackersCsv(items),
        "habits-to-break.csv" to habitsCsv(items), "collections.csv" to collectionsCsv(items), "tasks.csv" to tasksCsv(items),
    ) + noteFiles(items)

    /** Every note as a Markdown file, in a folder for each notebook; or [only] these, without one. */
    fun noteFiles(items: List<LifeItem>, only: List<LifeItem>? = null): Map<String, String> {
        val books = LifeNotes.books(items).associateBy { it.id }; val out = LinkedHashMap<String, String>(); val taken = HashSet<String>()
        (only ?: items.filter { it.kind == LifeKind.NOTE }).sortedBy { it.createdAt }.forEach { n ->
            val folder = if (only != null) "" else "notes/" + (books[n.ref]?.let { LifeNotes.fileName(it.title) + "/" } ?: ""); val name = LifeNotes.fileName(LifeNotes.name(n))
            var path = "$folder$name.md"; var i = 2; while (!taken.add(path.lowercase())) path = "$folder$name (${i++}).md"
            out[path] = LifeNotes.markdown(n)
        }
        return out
    }

    fun exports(context: Context) = File(context.cacheDir, "exports").apply { mkdirs() }

    fun share(context: Context, name: String, text: String, mime: String = "text/csv") {
        val f = File(exports(context), name).also { it.writeText(text) }
        send(context, f, mime)
    }

    fun shareZip(context: Context, files: Map<String, String>, name: String = "life-export-${LocalDate.now()}") {
        val f = File(exports(context), "$name.zip")
        ZipOutputStream(f.outputStream().buffered()).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        send(context, f, "application/zip")
    }

    fun send(context: Context, f: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", f)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), f.name))
    }
}
