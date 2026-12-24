package app.focusproject.life

import app.focusproject.data.LifeItem
import app.focusproject.life.ReportArt.esc
import app.focusproject.notes.Markdown

/** Notes as one page for paper: what a PDF of a note or of a whole notebook is made from. */
object NotesHtml {
    /** [photo] gives a picture as a data address, or null when it is gone. [people]: @names are shown with their sign, links by their names. */
    fun page(title: String, notes: List<LifeItem>, color: Int, photo: (String) -> String?): String {
        val tint = "#%06X".format(color and 0xFFFFFF); val one = notes.size == 1
        return buildString {
            append("<!doctype html><html><head><meta charset=\"utf-8\"><title>${esc(title)}</title><style>")
            append("@page{size:A4;margin:18mm 17mm}*{box-sizing:border-box}body{font:11pt/1.55 sans-serif;color:#1c1b1f;margin:0}h1{font-size:21pt;line-height:1.2;margin:0 0 2pt}h2,h3,h4{line-height:1.25;margin:15pt 0 4pt;page-break-after:avoid}h2{font-size:15pt}h3{font-size:12.5pt}h4{font-size:11pt}p{margin:0 0 7pt}")
            append(".when{color:#666;font-size:9pt;margin:0 0 13pt}.book{border-left:9pt solid $tint;padding:2pt 0 2pt 12pt;margin-bottom:18pt}.note{page-break-inside:auto;margin-bottom:22pt}.note+.note{border-top:.7pt solid #ddd;padding-top:16pt}")
            append(".li{margin:0 0 3pt;padding-left:16pt;text-indent:-14pt}.box{display:inline-block;width:9pt;height:9pt;border:1.1pt solid $tint;border-radius:2pt;margin-right:6pt;text-indent:0;vertical-align:-1pt}.box.on{background:$tint}.done{color:#777;text-decoration:line-through}blockquote{border-left:3pt solid $tint;margin:0 0 8pt;padding:2pt 0 2pt 10pt;color:#444}pre{background:#f4f4f4;border-radius:5pt;padding:8pt;font-size:9pt;white-space:pre-wrap}code{background:#f1f1f1;border-radius:3pt;padding:0 3pt;font-size:.92em}")
            append("table{border-collapse:collapse;margin:4pt 0 10pt;width:100%}td,th{border:.7pt solid #ccc;padding:4pt 6pt;text-align:left}img{max-width:100%;max-height:170mm;border-radius:7pt;display:block;margin:7pt 0}.cap{color:#666;font-size:9pt;margin:-3pt 0 9pt}hr{border:0;border-top:.7pt solid #ccc;margin:12pt 0}mark{background:#fff1a8}b.link{color:$tint;font-weight:600}</style></head><body>")
            if (!one) append("<div class=\"book\"><h1>${esc(title)}</h1><div class=\"when\" style=\"margin:0\">${notes.size} notes</div></div>")
            notes.forEach { n ->
                append("<div class=\"note\">").append(if (one) "<h1>${esc(LifeNotes.name(n))}</h1>" else "<h2 style=\"margin-top:0\">${esc(LifeNotes.name(n))}</h2>")
                append("<div class=\"when\">${LifeLogic.dayLabel(LifeLogic.dayOf(n.createdAt))}${LifeLogic.dayOf(n.updatedAt).takeIf { it != LifeLogic.dayOf(n.createdAt) }?.let { ", changed ${LifeLogic.dayLabel(it)}" }.orEmpty()}</div>")
                body(this, n, photo); append("</div>")
            }
            append("</body></html>")
        }
    }

    private fun body(out: StringBuilder, n: LifeItem, photo: (String) -> String?) {
        // A name taken from the first line is not said twice.
        var skip = n.title.isBlank()
        Markdown.parse(n.body.lineSequence().filterNot { LifeText.sounds(it).isNotEmpty() && LifeText.isMedia(it) }.joinToString("\n")).forEach { b ->
            if (skip && b !is Markdown.Blank) { skip = false; if ((b is Markdown.Heading && LifeText.plain(b.text).trim() == LifeNotes.name(n)) || (b is Markdown.Paragraph && LifeText.plain(b.text).trim() == LifeNotes.name(n))) return@forEach }
            when (b) {
                is Markdown.Heading -> (b.level + 1).coerceIn(2, 4).let { out.append("<h$it>${words(b.text)}</h$it>") }
                is Markdown.Paragraph -> out.append("<p>${words(b.text)}</p>")
                is Markdown.Bullet -> out.append("<div class=\"li\" style=\"margin-left:${b.indent * 14}pt\">${b.number?.let { "$it." } ?: "&bull;"}&ensp;${words(b.text)}</div>")
                is Markdown.Check -> out.append("<div class=\"li\" style=\"margin-left:${b.indent * 14}pt\"><span class=\"box${if (b.checked) " on" else ""}\"></span><span${if (b.checked) " class=\"done\"" else ""}>${words(b.text)}</span></div>")
                is Markdown.Quote -> out.append("<blockquote>${words(b.text)}</blockquote>")
                is Markdown.Code -> out.append("<pre>${esc(b.text)}</pre>")
                is Markdown.Table -> { out.append("<table><tr>"); b.header.forEach { out.append("<th>${words(it)}</th>") }; out.append("</tr>"); b.rows.forEach { r -> out.append("<tr>"); b.header.indices.forEach { i -> out.append("<td>${words(r.getOrElse(i) { "" })}</td>") }; out.append("</tr>") }; out.append("</table>") }
                is Markdown.Rule -> out.append("<hr>")
                is Markdown.Image -> if (!LifeText.isVideo(b.src)) photo(b.src)?.let { out.append("<img src=\"$it\">"); if (b.alt.isNotBlank() && b.alt != "picture") out.append("<div class=\"cap\">${esc(LifeText.plain(b.alt))}</div>") }
                is Markdown.MathBlock -> out.append("<p>${esc(Markdown.texToText(b.tex))}</p>")
                is Markdown.Blank -> {}
            }
        }
    }

    private fun words(t: String): String = spans(Markdown.inline(t)).replace("\n", "<br>")
    private fun spans(l: List<Markdown.Span>): String = l.joinToString("") { s -> when (s) {
        is Markdown.Plain -> esc(s.text)
        is Markdown.Styled -> when (s.style) { Markdown.Style.BOLD -> "b"; Markdown.Style.ITALIC -> "i"; Markdown.Style.STRIKE -> "s"; Markdown.Style.HIGHLIGHT -> "mark" }.let { "<$it>${spans(s.children)}</$it>" }
        is Markdown.InlineCode -> "<code>${esc(s.text)}</code>"
        is Markdown.Link -> if (s.url.startsWith("focus:")) "<b class=\"link\">${esc(s.label)}</b>" else esc(s.label) + if (s.label == s.url || s.url.startsWith("rec:")) "" else " (${esc(s.url)})"
        is Markdown.NoteLink -> esc(s.title); is Markdown.Tag -> "#" + esc(s.name); is Markdown.Math -> esc(Markdown.texToText(s.tex))
    } }
}
