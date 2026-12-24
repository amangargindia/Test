package app.rusreader

import app.rusreader.core.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.GZIPInputStream

/** Plays days made with the Kindle's own Lua code (src/test/lua/make_scenarios.lua) and expects the same after every step. */
class LuaParityTest {
    private class Fake : Clock {
        var day = "2026-12-10"; var sec = 0; var n = 0
        override fun now(): String { sec++; return "%sT10:%02d:%02d.000Z".format(day, sec / 60, sec % 60) }
        override fun today() = day
        override fun id() = "e${++n}"
    }

    private fun state(c: Core, stories: List<Story>, lemmas: List<String>) = buildString {
        for (l in lemmas) c.card(l).let { append("$l ${c.status(l).key} ${it.status} ${it.next} ${it.reps} ${it.last} ${it.interval} ${it.lapses} ${"%.2f".format(it.ease)} ${c.meaning(l)}\n") }
        append("due ${c.deck(Core.Deck.DUE).joinToString(" ")}\nlearning ${c.deck(Core.Deck.LEARNING).joinToString(" ")}\nknown ${c.deck(Core.Deck.KNOWN).joinToString(" ")}\n")
        for (s in stories) c.storyWords(s).let { (a, b) -> append("${s.id} [${a.joinToString(" ")}] [${b.joinToString(" ")}] ${if (c.isDone(s.id) != null) 1 else 0} ${c.tags(s.id).joinToString(",")}\n") }
        append("unread ${c.unread().joinToString(" ") { it.id }}\n${c.needed} ${c.flag("readerAutoKnown")} ${c.setting("llmEffort")} ${c.setting("promptTopic")} ${c.int("storyLengthWords")}")
    }
    private fun expected(o: JsonObject) = buildString {
        fun i(e: kotlinx.serialization.json.JsonElement) = e.num!!.toInt()
        for (w in o["words"].arr!!) (w as JsonArray).let { append("${it[0].str} ${it[1].str} ${it[2].str} ${it[3].str} ${i(it[4])} ${it[5].str} ${i(it[6])} ${i(it[7])} ${"%.2f".format(it[8].num)} ${it[9].str}\n") }
        append("due ${o["due"].str}\nlearning ${o["learning"].str}\nknown ${o["known"].str}\n")
        for (s in o["stories"].arr!!) (s as JsonArray).let { append("${it[0].str} [${it[1].str}] [${it[2].str}] ${i(it[3])} ${it[4].str}\n") }
        append("unread ${o["unread"].str}\n${i(o["grad"]!!)} ${o["auto"].bool} ${o["effort"].str} ${o["topic"].str} ${i(o["size"]!!)}")
    }

    @Test fun sameAsTheKindle() {
        val text = GZIPInputStream(javaClass.getResourceAsStream("/lua-scenarios.bin")!!).bufferedReader().readText()
        var steps = 0
        json.parseToJsonElement(text).arr!!.forEachIndexed { n, e ->
            val sc = e.obj!!; val clock = Fake(); val core = Core(clock, places = false)
            val data = sc["data"].obj!!; val applied = HashSet<String>()
            core.load(WordsDoc.of(data), ReaderDoc.of(sc["reader"].obj), emptyList())
            val stories = core.reader.stories; val by = stories.associateBy { it.id }
            val lemmas = sc["first"].obj!!["words"].arr!!.map { (it as JsonArray)[0].str!! }
            sc["texts"].arr!!.forEachIndexed { i, t ->
                val s = stories[i]
                assertEquals((t as JsonArray)[0].str, s.paragraphs.joinToString(" ") { p -> p.joinToString(",") { "${it + 1}" } })
                assertEquals(t[1].str, s.tokens.joinToString(" ") { "${it.form}/${it.sentence + 1}/${core.lemma(s, it.form)}/${core.readings(s, it.form).joinToString("+")}" })
            }
            assertEquals("scenario $n at the start", expected(sc["first"].obj!!), state(core, stories, lemmas))
            sc["steps"].arr!!.forEachIndexed { k, x ->
                val o = x.obj!!; val op = o["op"].str!!; val st = by[o["story"].str]
                val made: Event? = when (op) {
                    "tap" -> core.tap(st!!, o["n"].num!!.toInt() - 1, o["last"].str)!!.also { assertEquals(o["lemma"].str, it.lemma) }.event
                    "review" -> core.review(o["l"].str!!, Grade.entries.first { it.key == o["g"].str }).also { assertEquals(o["out"].str, it?.outcome?.key) }?.event
                    "status" -> core.setStatus(o["l"].str!!, Status.entries.first { it.key == o["to"].str }, meaning = "mine")
                    "set" -> core.set(o["key"].str!!, o["v"].let { it.str ?: it.bool ?: it.num })
                    "done" -> core.markDone(st!!.id)
                    "tags" -> core.setTags(st!!.id, o["tags"].arr!!.map { it.str!! })
                    "fix" -> core.setFix(o["f"].str!!, o["l"].str!!)
                    "auto" -> { assertEquals(o["count"].num!!.toInt(), core.autoKnown(st!!, o["from"].num!!.toInt() - 1 until o["to"].num!!.toInt(), emptySet()).size); null }
                    "day" -> { clock.day = o["day"].str!!; clock.sec = 0; null }
                    else -> { applied += o["ids"].str!!.split(' ').filter { it.isNotEmpty() }; core.load(WordsDoc.of(JsonObject(data + ("kindleApplied" to JsonObject(applied.associateWith { prim("x") }))))); null }
                }
                val at = "scenario $n, step $k, $op"
                o["ev"].obj.let { want -> assertEquals(at, want?.toSortedMap()?.mapValues { v -> v.value.num ?: v.value }, made?.json?.toSortedMap()?.mapValues { v -> v.value.num ?: v.value }) }
                assertEquals(at, expected(o["after"].obj!!), state(core, stories, lemmas))
                // The same again from the outbox alone, as after a restart.
                if (k % 10 == 9) { val again = Core(clock, places = false); again.load(core.words, core.reader, core.events); if (op != "x") assertEquals("$at, reopened", state(core.also { it.load() }, stories, lemmas), state(again, stories, lemmas)) }
                steps++
            }
        }
        assertTrue("played $steps steps", steps == 2400)
    }
}
