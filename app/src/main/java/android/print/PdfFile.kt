package android.print

import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Writes what a [PrintDocumentAdapter] would print straight into a PDF file, without the print dialog. It lives in this
 * package because Android lets only it extend the two callbacks. Where a phone refuses that, [write] throws, and the
 * caller opens the print dialog, which has "Save as PDF" too.
 */
object PdfFile {
    val A4: PrintAttributes get() = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setResolution(PrintAttributes.Resolution("pdf", "pdf", 600, 600)).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build()

    /** Call on the main thread. [done] gets null when the file is whole, or what went wrong. */
    fun write(adapter: PrintDocumentAdapter, file: File, attributes: PrintAttributes = A4, done: (String?) -> Unit) {
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_READ_WRITE)
        var over = false
        fun end(problem: String?) { if (over) return; over = true; runCatching { fd.close() }; runCatching { adapter.onFinish() }; done(problem) }
        try {
            adapter.onStart()
            adapter.onLayout(null, attributes, CancellationSignal(), object : PrintDocumentAdapter.LayoutResultCallback() {
                override fun onLayoutFinished(info: PrintDocumentInfo?, changed: Boolean) {
                    try {
                        adapter.onWrite(arrayOf(PageRange.ALL_PAGES), fd, CancellationSignal(), object : PrintDocumentAdapter.WriteResultCallback() {
                            override fun onWriteFinished(pages: Array<out PageRange>?) = end(if (pages.isNullOrEmpty()) "Nothing was written" else null)
                            override fun onWriteFailed(error: CharSequence?) = end(error?.toString() ?: "The PDF could not be written")
                            override fun onWriteCancelled() = end("Stopped")
                        })
                    } catch (e: Throwable) { end(e.message ?: e.toString()) }
                }
                override fun onLayoutFailed(error: CharSequence?) = end(error?.toString() ?: "The page could not be laid out")
                override fun onLayoutCancelled() = end("Stopped")
            }, null)
        } catch (e: Throwable) { over = true; runCatching { fd.close() }; throw e }
    }
}
