package app.rusreader

import app.rusreader.core.*
import app.rusreader.data.Rus
import app.rusreader.ui.Sitting
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Words, texts, grammar, progress and a sitting of cards. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])
class LogicTest {
    private fun rus(auto: Boolean = false): Rus = World.rus(World.cloud(auto), back = java.util.concurrent.Executor { it.run() }.asCoroutineDispatcher(), main = Dispatchers.Unconfined).also { it.look.autoSync = false; it.start(); runBlocking { it.awaitReady(); it.syncNow() } }

    @Test fun aSittingOfCards() {
        val r = rus(); val s = Sitting(r, "t", listOf("письмо", "вопрос", "случай")); val was = r.core.card("письмо")
        s.answer(Grade.AGAIN); assertEquals("comes back at the end", listOf("письмо", "вопрос", "случай", "письмо"), s.queue); assertTrue(s.repeated("письмо"))
        assertTrue(s.canUndo); s.undo(); assertEquals(0, s.at); assertEquals(3, s.queue.size); assertEquals(was.reps, r.core.card("письмо").reps); assertEquals(0, r.core.events.size)
        s.answer(Grade.AGAIN); s.answer(Grade.GOOD); s.skip(); s.answer(Grade.AGAIN); assertTrue("only once", s.over); assertEquals(4, s.queue.size); assertEquals(listOf("письмо"), s.hard); assertEquals(3, s.answered)
        s.undo(); s.undo(); assertEquals("случай", s.word)
    }

    @Test fun fiveDaysMakeAWordKnown() {
        val r = rus(); val now = World.now
        try {
            var days = 0
            while (r.core.card("помнить").status == "learning") { assertTrue(days++ < 8); r.change { review("помнить", Grade.GOOD) }; r.change { review("помнить", Grade.GOOD) }; World.now += 86_400_000L }
            assertEquals("two answers on one day count once", 5, days)
        } finally { World.now = now }
    }

    @Test fun sentencesOfAText() {
        assertEquals(listOf("Это т. Иванов.", "Он живёт на ул. Мира.", "Да!", "— Кто там? — спросил он."), TextMaker.split("Это т. Иванов. Он живёт на ул. Мира. Да! — Кто там? — спросил он.").let { l -> if (l.size == 5) l.take(3) + (l[3] + " " + l[4]) else l })
        assertEquals(listOf("А. С. Пушкин родился в Москве.", "Он писал стихи…", "«Хорошо!»", "Конец"), TextMaker.split("А. С. Пушкин родился в Москве. Он писал стихи… «Хорошо!» Конец"))
    }

    @Test fun aTextOfYourOwn() = runBlocking {
        val r = rus(); val s = r.story(r.addText("Проба", "Вчера Марина шла далеко по улице. Марина несла странные письма.\n\nУ неё были большие глаза."))!!
        assertEquals(3, s.sentences.size); assertEquals("далеко", r.core.lemma(s, "далеко")); assertEquals("письмо", r.core.lemma(s, "письма")); assertEquals("улица", r.core.lemma(s, "улице")); assertEquals("странный", r.core.lemma(s, "странные"))
        assertTrue("a name inside a sentence", r.core.isName(s, "Марина")); assertEquals(Status.IGNORED, r.core.status("марина", s, "Марина")); assertEquals(Status.LEARNING, r.core.status("письмо"))
    }

    @Test fun strangeTexts() = runBlocking {
        val r = rus()
        for (t in listOf("a", "...", "12 345", "English only. No Russian.", "Ё".repeat(5000), "да ".repeat(20_000), "\u0301Приве\u0301т\u0000 мир", "\uD83D\uDE00 мир \uD83D\uDE00", "—", "\t\n \n")) { val s = r.story(r.addText("", t)); if (s != null) { r.core.known(s); r.core.storyWords(s); s.tokens.forEach { k -> assertTrue(k.end <= s.sentences[k.sentence].ru.length) } } }
    }

    @Test fun notHisWord() = runBlocking {
        val r = rus(); val s = r.story("s-cat")!!; assertEquals(listOf("стать", "сталь"), r.core.readings(s, "стало")); r.change { setFix("Стало", "сталь") }
        assertEquals("сталь", r.core.lemma(s, "стало")); r.change { setFix("Стало", "стать") }; assertEquals("стать", r.core.lemma(s, "стало"))
    }

    @Test fun grammarNotes() {
        val n = GrammarNote.parse("\"о работе\" — Prepositional singular after \"о\" meaning about; работа • \"о странном письме\" — Prepositional singular after \"о\"; adjective agrees with the noun")
        assertEquals(2, n.size); assertEquals(Case.PRE, n[0].case); assertEquals("о", n[0].after); assertEquals(listOf("о странном письме"), n[1].phrases)
        assertEquals(emptyList<GrammarNote>(), GrammarNote.parse("")); assertEquals(emptyList<GrammarNote>(), GrammarNote.parse("no quotes here"))
        assertEquals(Case.GEN, GrammarNote.parse("\"три дня\" — Genitive singular after the number три; nominative день")[0].case)
    }

    @Test fun lessonsAreWhole() {
        assertEquals(Topic.all.size, Topic.all.map { it.id }.distinct().size); assertTrue(Topic.all.size > 40)
        for (t in Topic.all) { assertTrue(t.id, t.title.isNotBlank() && t.line.isNotBlank() && t.lesson.isNotEmpty())
            for (b in t.lesson) when (b) { is Topic.T -> assertEquals("${t.id}: rows of one length", 1, b.rows.map { it.size }.distinct().size); is Topic.X -> assertTrue(t.id, b.ru.any(Ru::isLetter) && b.en.isNotBlank()); is Topic.P -> assertTrue(b.text.isNotBlank()) }
            assertFalse("${t.id}: a Latin letter inside a Russian word", Regex("[а-яё][a-z]|[a-z][а-яё]", RegexOption.IGNORE_CASE).containsMatchIn((t.ru + t.lesson.filterIsInstance<Topic.X>().joinToString { it.ru }))) }
    }

    @Test fun questionsHaveOneRightAnswer() = runBlocking {
        val r = rus(); val stories = r.allStories(); var n = 0
        for (t in Topic.all) { val ex = Practice.examples(t, stories); repeat(5) { seed ->
            for (q in Practice.questions(t, ex, { w -> r.forms.of(w) }, { e, f -> r.core.lemma(stories.first { it.id == e.story }, f) }, random = kotlin.random.Random(seed))) { n++
                assertTrue(q.options.size in 3..4); assertEquals("${t.id} ${q.options}", q.options.size, q.options.distinct().size); val right = q.options[q.right]
                if (q.gap) assertEquals(Ru.norm(right), Ru.norm(q.example.sentence.ru.substring(q.example.at.first, q.example.at.last + 1))) else assertEquals(q.example.note.case!!.label, right) } } }
        assertTrue("$n questions", n > 100)
    }

    @Test fun progressCounts() {
        val r = rus(); val p = r.progress(); assertFalse(p.todayDone); assertEquals("eight days of cards and one with only a story", 9, p.streak); assertEquals(World.learning.size, p.learningNow)
        r.change { review("письмо", Grade.GOOD) }; r.read(150); val q = r.progress(); assertTrue(q.todayDone); assertEquals(10, q.streak); assertTrue(q.best >= 10); assertEquals(1, q.last14.last().reviews); assertEquals(3, q.last14.last().minutes)
        assertTrue(q.recall!! in 50..100); assertEquals(14, q.last14.size)
    }

    @Test fun tagsAreClean() { assertEquals("новый год", Core.cleanTag("  #Новый,  Год ")); assertNull(Core.cleanTag(" #, ")); assertEquals(24, Core.cleanTag("я".repeat(60))!!.length) }

    @Test fun findsAnyForm() { val r = rus(); assertEquals(listOf("письмо"), r.forms.find(setOf("письмами"))["письмами"]); assertNull(r.forms.find(setOf("щщщ"))["щщщ"]) }

    @Test fun errorsSayWhatToDo() { RrError.book.keys.forEach { val e = RrError(it); assertTrue(it, e.title.endsWith(".") && e.advice.endsWith(".")) }; assertEquals("RR-NET-01", RrError.of(java.net.UnknownHostException()).code); assertEquals("RR-SYNC-401", RrError.http(401).code) }
}
