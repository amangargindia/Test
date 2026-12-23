package app.rusreader

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import app.rusreader.core.*
import app.rusreader.data.*
import app.rusreader.ui.Sitting
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/** Small things found by rereading and by using it at random. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h840dp-mdpi")
class PolishTest : Walk() {
    private fun texts() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), true).fetchSemanticsNodes().flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }
    private fun examples() = until("examples") { rule.onAllNodesWithText("In your stories", true).fetchSemanticsNodes().isNotEmpty() }
    private fun open(route: String) { rule.runOnUiThread { rus.asked.value = route }; until { rus.asked.value == null } }

    @Test fun everyChangeIsSeen() {
        start(); val id = runBlocking { rus.addText("Мой текст", "Дом стоит у моря.") }
        val seen = HashSet<Long>(); seen += rus.tick.value
        repeat(4) { i -> rus.setTags(id, listOf("a$i")); assertTrue("tick after a tag", seen.add(rus.tick.value)); rus.change { setStatus("туда", if (i % 2 == 0) Status.KNOWN else Status.NEW) }; assertTrue("tick after a word", seen.add(rus.tick.value)) }
    }

    @Test fun aClosedPageStartsAnew() {
        start(); tap("Read"); page(); turn(4); tap("I have read it"); see("Finished"); back()
        tab("Stories"); tap("Поезд к морю"); page()
        assertTrue("opens on its first page", texts().any { it.startsWith("1 of") }); back()
        assertFalse(rus.kept.keys.any { it.startsWith("end/") })
    }

    @Test fun anExampleOpensItsSentence() {
        start { look.size = 30 }; tap("Read"); page(); turn(1); val was = rus.shelf.value.getValue("s-sea").pos; assertTrue(was > 0); val opened = rus.shelf.value.getValue("s-sea").opened; back()
        World.now += 60_000; open("word/телефон"); examples(); tap("Старик вышел", true)
        until("the page with the sentence") { places("телефон") != null }; assertNull("not the first page", places("далеко"))
        assertEquals("the reading place stays", was, rus.shelf.value.getValue("s-sea").pos); assertEquals(opened, rus.shelf.value.getValue("s-sea").opened); shot("30-sentence")
        turn(1); until { rus.shelf.value.getValue("s-sea").pos > was }
        back(); see("In your stories"); World.now -= 60_000
    }

    @Test fun wordsFromOtherApps() {
        start(); assertNull(rus.take("Nothing Russian here")); assertNull(rus.take("")); assertNull(rus.take("A long English text with one слово in it"))
        open(rus.take(" «поездом», ")!!); until("the dictionary word") { "поезд" in texts() }; see("train")
        open(rus.take("В доме никого нет. Все уехали.", "Записка")!!); see("Записка"); see("Read it: 6 words"); tap("Read it: 6 words"); page(); assertEquals("", rus.draft.text)
        assertEquals("Записка", rus.shelf.value.values.first { it.local }.title)
        val a = org.robolectric.Robolectric.buildActivity(LookUpActivity::class.java, android.content.Intent(android.content.Intent.ACTION_PROCESS_TEXT).putExtra(android.content.Intent.EXTRA_PROCESS_TEXT, "hello")).create().get()
        assertTrue(a.isFinishing); assertEquals("There is no Russian in this text", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        var page = ""; val was = Rus.opener; Rus.opener = { c, p -> page = p; android.content.Intent(c, ComponentHost::class.java) }
        try { org.robolectric.Robolectric.buildActivity(LookUpActivity::class.java, android.content.Intent().putExtra(android.content.Intent.EXTRA_PROCESS_TEXT, "Море")).create(); assertEquals("find/море", page) } finally { Rus.opener = was }
    }
    class ComponentHost : android.app.Activity()

    @Test fun undoAfterABrokenSync() {
        start(); val e = rus.change { review("письмо", Grade.GOOD) }!!.event; assertTrue(rus.canUndo(e))
        // The list arrives in the cloud, but its answer is lost.
        cloud.during = { if (it == "put kobox") { cloud.during = null; cloud.put("kobox", jsonOf("v" to 1, "ev" to rus.core.events.map { x -> x.json })); throw java.io.IOException("cut off") } }
        rule.runOnUiThread { runBlocking { runCatching { rus.syncNow() } } }
        assertFalse("it may have arrived", rus.canUndo(e)); assertFalse(rus.undo(e)); rule.runOnUiThread { runBlocking { rus.syncNow() } }; assertEquals(1, rus.core.events.size); assertEquals(0, rus.unsent)
        val n = rus.change { setStatus("туда", Status.KNOWN) }!!; rule.runOnUiThread { runBlocking { rus.syncNow() } }; rus.setBack(listOf(n)); assertEquals("made new again although it was sent", Status.NEW, rus.core.status("туда"))
    }

    @Test fun sortingGoesOnFromWhatIsLeft() {
        start(); val first = rus.core.toSort().take(4).map { it.key }; tab("Words"); tap("Sort new words"); tap("Skip"); back()
        rus.change { setStatus(first[1], Status.KNOWN) }; tap("Sort new words"); until { true }; assertTrue(first[2], rus.core.row(first[2])!!.word in texts()); val s = rus.kept["sorting"] as Sitting
        assertEquals(first[2], s.word); assertFalse(first[1] in s.queue); assertEquals("a skipped word is not asked twice", 1, s.queue.count { it == first[0] })
    }

    @Test fun countsAndLists() {
        start(); rus.change { setStatus("бармаглот", Status.LEARNING) }; assertTrue(rus.core.everyWord().any { it.key == "бармаглот" }); rus.change { setStatus("бармаглот", Status.NEW) }; assertFalse(rus.core.everyWord().any { it.key == "бармаглот" })
        assertTrue(rus.waiting(), Regex("""\d+ cards due, 2 stories to read""").matches(rus.waiting()))
        val before = rus.progress().activeDays
        cloud.past = kotlinx.serialization.json.JsonArray(listOf(jsonOf("client_id" to "old1", "title" to "Старое", "created_at" to "2025-03-03T10:00:00Z", "blocks" to listOf(jsonOf("ru" to "Дом стоит.", "en" to "", "gr" to "")))))
        rule.runOnUiThread { runBlocking { assertEquals(1, rus.pastStories()) } }; assertEquals("a story brought back is not a day of reading", before, rus.progress().activeDays)
    }

    @Test fun midnight() {
        start(); val was = rus.waiting(); val calls = cloud.calls.size; World.now += 26 * 3_600_000L
        try { assertFalse(rus.waiting() == was); rule.mainClock.advanceTimeBy(21_000); until("the page of the new day") { texts().any { it.startsWith(rus.core.deck(Core.Deck.DUE).size.toString()) } }
            rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); until("a sync on coming back") { cloud.calls.size > calls && !rus.sync.value.busy }
        } finally { World.now -= 26 * 3_600_000L }
    }

    @Test fun theConnectionComesBack() {
        start(); cloud.offline = true; rule.runOnUiThread { rus.makeStory() }; until("the failure") { rus.making.value?.error != null }; assertEquals("RR-NET-01", rus.making.value!!.error!!.code); see("No connection.")
        cloud.offline = false; rule.runOnUiThread { rus.syncByHand() }; until("sync") { !rus.sync.value.busy && rus.making.value == null }; rule.onAllNodesWithText("No connection.").assertCountEquals(0)
        cloud.asked = Cloud.Asked(false, false, 401, "no"); rule.runOnUiThread { rus.makeStory() }; until("another failure") { rus.making.value?.error != null }
        rule.runOnUiThread { rus.syncByHand() }; until("sync") { !rus.sync.value.busy }; assertNotNull("this one is not about the network", rus.making.value?.error)
    }

    @Test fun longSpeechIsCut() {
        val s = "Он шёл домой. ".repeat(700).trim(); val p = RussianVoice.cut(s, 3999)
        assertTrue(p.all { it.length <= 3999 }); assertEquals(s, p.joinToString("")); assertTrue(p.dropLast(1).all { it.trimEnd().endsWith('.') })
        assertEquals(listOf("а".repeat(10), "а".repeat(5)), RussianVoice.cut("а".repeat(15), 10)); assertEquals(listOf("да"), RussianVoice.cut("да", 10))
    }

    @Test fun aPhoneCallStopsTheVoice() {
        start(); val v = RussianVoice(World.ctx, rus.look); var ended = 0; v.play(listOf(0 to "Раз.", 1 to "Два.")) { ended++ }
        val t = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance(); shadowOf(t).onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS); shadowOf(android.os.Looper.getMainLooper()).idle()
        if (v.state.value != RussianVoice.State.READY) return   // no Russian voice in this imitation
        val audio = shadowOf(World.ctx.getSystemService(android.media.AudioManager::class.java)); audio.lastAudioFocusRequest.audioFocusRequest.let { shadowOf(android.os.Looper.getMainLooper()).idle(); World.ctx.sendBroadcast(android.content.Intent(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)) }
        shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals("the button goes back", 1, ended); assertNull(v.now.value)
    }

    @Test fun questionsAreAsManyAsCanBe() {
        start(); val all = runBlocking { rus.allStories() }; val by = all.associateBy { it.id }
        for (t in Topic.all) { val ex = Practice.examples(t, all); if (ex.isEmpty()) continue
            for (n in listOf(1, 3)) { val q = Practice.questions(t, ex, rus.forms::of, { e, f -> rus.core.lemma(by[e.story], f) }, n, Random(1)); assertTrue(q.size <= n); q.forEach { assertEquals(by.getValue(it.example.story).sentences[it.example.n].ru, it.example.sentence.ru) } } }
    }
}

/**
 * Taps whatever can be tapped, in any order, for a while. Nothing may break, and no change may be lost.
 * On a small screen: at the size of a phone, dialogs with a text field never come to rest in Robolectric.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w320dp-h470dp-mdpi")
class RandomUseTest : Walk() {
    @Test fun seed1() = play(1); @Test fun seed2() = play(2); @Test fun seed3() = play(3); @Test fun seed4() = play(4)
    @Test fun seed5() = play(5); @Test fun seed6() = play(6)

    private fun play(seed: Int) {
        val r = Random(seed); start(autoKnown = seed % 2 == 0) { look.paged = seed % 3 != 0; firstLook = 5; everyLook = 5 }; rus.look.autoSync = false
        val steps = System.getProperty("russian.steps").orEmpty().toIntOrNull() ?: 220; val did = ArrayDeque<String>(); val words = listOf("дом", "мор", "самовар", "house", "Привет, как дела?", "", "12"); val tapped = HashMap<String, Int>(); val pages = HashSet<String>()
        try { repeat(steps) { i ->
            when (r.nextInt(24)) {
                0, 1 -> { did += "back"; left = false; back() }
                2 -> { did += "sync"; cloud.offline = r.nextInt(4) == 0; cloud.conflicts = r.nextInt(2); rule.runOnUiThread { rus.syncByHand() }; until("sync") { !rus.sync.value.busy } }
                3 -> { did += "later"; World.now += r.nextLong(1_000, 9 * 3_600_000L) }
                4 -> { did += "asked"; rule.runOnUiThread { rus.asked.value = listOf("cards", "read", "word/дом", "find/поездом", "addtext", "nonsense/x", "read/gone", "topic/gone", "practice/gone", "read/s-sea@3", "read/s-sea@999").random(r) } }
                5 -> if (r.nextInt(3) == 0) { did += "turn the phone"; rule.activityRule.scenario.recreate(); rule.runOnUiThread { rule.activity.setContentView(androidx.compose.ui.platform.ComposeView(rule.activity).also { v -> v.setContent { app.rusreader.ui.RussianApp(rus, app.rusreader.ui.Links(listOf(app.rusreader.ui.Links.Project("1", "Life")), { opened += it }, {}, {}), 0f) { left = true } } }) } }
                6 -> { val f = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes(); if (f.isNotEmpty()) { val t = words.random(r); did += "type $t"; val n = f.random(r); rule.runOnUiThread { n.config[SemanticsActions.SetText].action?.invoke(androidx.compose.ui.text.AnnotatedString(t)) } } }
                7 -> { val n = rule.onAllNodes(SemanticsMatcher.keyIsDefined(app.rusreader.ui.WordPlace), true).fetchSemanticsNodes(); if (n.isNotEmpty()) { did += "touch the page"; val y = r.nextFloat(); val x = r.nextFloat(); rule.onAllNodes(isRoot()).onLast().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * x, height * (0.1f + 0.8f * y))) } } }
                else -> {
                    val all = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { SemanticsProperties.Disabled !in it.config }; if (all.isNotEmpty()) { val n = all.random(r)
                        val name = (n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: "?").take(40); did += name; tapped.merge(name, 1, Int::plus)
                        rule.runOnUiThread { n.config[SemanticsActions.OnClick].action?.invoke() } } }
            }
            while (did.size > 40) did.removeFirst()
            shadowOf(android.os.Looper.getMainLooper()).idle(); rule.waitForIdle(); pages += rule.onAllNodes(isHeading()).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text }
            if (i % 40 == 39) { shot("40-random-$seed-$i") }
        } } catch (t: Throwable) { throw AssertionError("after " + did.takeLast(12).joinToString(" > "), t) }
        println("RANDOM $seed: ${rus.core.events.size} changes, ${tapped.size} different buttons, headings " + pages.sorted().take(60))
        cloud.offline = false; cloud.conflicts = 0; val status = rus.core.events.filter { it.kind == "s" }.map { it.s("l") }.distinct().associateWith { rus.core.status(it) }; val n = rus.core.events.map { it.id }.toSet()
        until("the last sync") { !rus.sync.value.busy }; rule.runOnUiThread { rus.syncByHand() }; until("sent") { rus.sync.value.let { !it.busy && it.error == null } && rus.unsent == 0 }
        assertTrue("nothing lost", Outbox.of(cloud.doc("kobox")).map { it.id }.toSet().containsAll(n)); status.forEach { (l, s) -> assertEquals(l, s, rus.core.status(l)) }
        World.now = java.time.LocalDateTime.parse("${World.TODAY}T18:30:00").atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}
