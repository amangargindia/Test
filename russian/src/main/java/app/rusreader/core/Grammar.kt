package app.rusreader.core

/** One of the story job's grammar notes: the words it is about and what it says, for example `"по улице" - Dative singular after "по"`. */
class GrammarNote(val phrases: List<String>, val text: String) {
    private val low = text.lowercase()
    /** The first statement; what follows often explains the dictionary form. */
    private val head = low.substringBefore(';')
    val case: Case? = Case.entries.mapNotNull { c -> head.indexOf(c.key).takeIf { it >= 0 }?.let { c to it } }.minByOrNull { it.second }?.first
    val after: String? = Regex("""(?:after|with) ["“«]([а-яё]+)["”»]""").find(head)?.groupValues?.get(1)
    val plural get() = "plural" in head
    fun says(vararg any: String) = any.any { it in low }
    fun leads(vararg any: String) = any.any { it in head }

    companion object {
        private val quoted = Regex("""["“«]([^"”»]+)["”»]""")
        fun parse(gr: String): List<GrammarNote> = gr.split(" • ", "\n").mapNotNull { part ->
            val p = part.trim().trimStart('•', '-', ' ')
            val cut = Regex("""["”»]\s+[—–-]\s+""").find(p)
            val headText = if (cut != null) p.substring(0, cut.range.first + 1) else quoted.find(p)?.value.orEmpty()
            val phrases = quoted.findAll(headText).map { it.groupValues[1] }.filter { ph -> ph.any(Ru::isLetter) }.toList()
            val text = (if (cut != null) p.substring(cut.range.last + 1) else p.removePrefix(headText)).trim().trimEnd('.')
            if (phrases.isEmpty() || text.isEmpty()) null else GrammarNote(phrases, text.replaceFirstChar { it.uppercase() })
        }
    }
}

enum class Case(val key: String, val label: String, val asks: String) {
    NOM("nominative", "Nominative", "кто? что?"), ACC("accusative", "Accusative", "кого? что? куда?"), GEN("genitive", "Genitive", "кого? чего? чей?"),
    DAT("dative", "Dative", "кому? чему?"), INS("instrumental", "Instrumental", "кем? чем?"), PRE("prepositional", "Prepositional", "о ком? о чём? где?")
}

/** A topic of Russian grammar with a short lesson. [fits] finds it in the notes of the stories. */
class Topic(val id: String, val group: String, val title: String, val ru: String, val line: String, val lesson: List<Block>, val fits: (GrammarNote) -> Boolean = { false }) {
    sealed interface Block
    class P(val text: String) : Block
    /** The first row is the heading. */
    class T(val rows: List<List<String>>) : Block
    class X(val ru: String, val en: String) : Block

    companion object {
        val all: List<Topic> by lazy { Lessons.all }
        val by: Map<String, Topic> by lazy { all.associateBy { it.id } }
        val groups: List<String> by lazy { all.map { it.group }.distinct() }
    }
}

/** What you do with the topics; kept on this phone. [own] topics are the ones you added yourself. */
data class Study(
    val id: String, val state: State = State.NONE, val since: String = "", val done: String = "", val note: String = "",
    val right: Int = 0, val wrong: Int = 0, val row: Int = 0, val title: String = "", val group: String = "",
) {
    enum class State { NONE, STUDYING, DONE }
    val own get() = id.startsWith("own-")
    /** How full the circle is: ten right answers in a row, or done. */
    val ring get() = if (state == State.DONE) 1f else (row / 10f).coerceIn(0f, 1f)
}

/** Questions made from sentences you have read and the notes of the story job; nothing is made up. */
object Practice {
    /** A sentence with a note: [at] is where the phrase stands. */
    class Example(val story: String, val storyTitle: String, val sentence: Sentence, val note: GrammarNote, val at: IntRange, val n: Int = 0)
    class Question(val ask: String, val example: Example, val gap: Boolean, val options: List<String>, val right: Int)

    fun examples(topic: Topic, stories: List<Story>): List<Example> = stories.flatMap { st -> st.sentences.flatMapIndexed { i, s -> s.notes.filter(topic.fits).mapNotNull { n -> place(s, n)?.let { Example(st.id, st.title, s, n, it, i) } } } }
        .distinctBy { it.sentence.ru + it.note.phrases }

    fun place(s: Sentence, n: GrammarNote): IntRange? {
        val t = Ru.norm(s.ru).takeIf { it.length == s.ru.length } ?: s.ru.lowercase()
        for (p in n.phrases) {
            val q = Ru.norm(p); var i = t.indexOf(q)
            while (i >= 0) { if ((i == 0 || !Ru.isLetter(t[i - 1])) && (i + q.length >= t.length || !Ru.isLetter(t[i + q.length]))) return i until i + q.length; i = t.indexOf(q, i + 1) }
        }
        return null
    }

    /** The word of the phrase that carries the grammar: its last word ("по улице": улице). */
    private fun carrier(e: Example): Ru.Token? = Ru.tokenize(e.sentence.ru).lastOrNull { it.start >= e.at.first && it.end <= e.at.last + 1 }

    /** Up to [n] questions. [forms] gives the other forms of a word, to choose the right one among. */
    fun questions(topic: Topic, examples: List<Example>, forms: (Set<String>) -> Map<String, List<String>>, lemma: (Example, String) -> String, n: Int = 10, random: kotlin.random.Random = kotlin.random.Random.Default): List<Question> {
        val pick = examples.shuffled(random).take(n * 4)   // not every example makes a question
        val words = pick.associateWith { e -> carrier(e)?.let { lemma(e, it.form) } }
        val table = forms(words.values.filterNotNull().toSet())
        var i = -1
        return pick.asSequence().mapNotNull { e -> i++
            val w = carrier(e)
            val right = w?.form?.lowercase()
            val others = right?.let { r -> table[words[e]].orEmpty().filter { Ru.norm(it) != Ru.norm(r) && it.firstOrNull() == r.firstOrNull() && !twin(it, r) }.sortedBy { distance(Ru.norm(it), Ru.norm(r)) }.take(6).shuffled(random).take(3) }.orEmpty()
            val case = e.note.case
            if (others.size >= 2 && (i % 2 == 0 || case == null)) {
                val at = w!!.start until w.end
                val o = (others + right!!).shuffled(random)
                Question("Which form fits?", Example(e.story, e.storyTitle, e.sentence, e.note, at, e.n), true, o, o.indexOf(right))
            } else if (case != null) {
                val o = (Case.entries.filter { it != case }.shuffled(random).take(3) + case).sortedBy { it.ordinal }
                Question("Which case is this?", e, false, o.map { it.label }, o.indexOf(case))
            } else null
        }.take(n).toList()
    }

    /** "Улицей" and "улицею" are the same form; the old one must not stand there as a wrong answer. */
    private fun twin(a: String, b: String): Boolean {
        fun modern(s: String) = Ru.norm(s).let { if (it.endsWith("ою") || it.endsWith("ею")) it.dropLast(1) + "й" else it }
        return modern(a) == modern(b)
    }

    private fun distance(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { var prev = d[0]; d[0] = i; for (j in 1..b.length) { val t = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1); prev = t } }
        return d[b.length]
    }
}
