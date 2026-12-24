package app.rusreader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.rusreader.core.*
import app.rusreader.data.Rus
import kotlinx.serialization.json.*
import java.io.File

/** A cloud in memory that behaves as the edge function does: versions, conflicts, "unchanged". */
class FakeCloud : Cloud {
    private val docs = HashMap<String, Pair<String, String>>(); private var n = 0
    var offline = false; var conflicts = 0; val calls = ArrayList<String>(); var jobs = ArrayDeque<JsonObject>(); var asked = Cloud.Asked(true, false, 204, ""); var past = JsonArray(emptyList())
    /** Runs in the middle of a request, as another device or a quick finger would. */
    var during: ((String) -> Unit)? = null
    fun put(doc: String, o: JsonObject) { docs[doc] = o.toString() to "2026-12-22T00:00:00.%06dZ".format(++n) }
    fun doc(doc: String): JsonObject? = docs[doc]?.let { parseObject(it.first) }
    private fun call(s: String) { calls += s; during?.invoke(s); if (offline) throw java.io.IOException("offline") }
    override fun get(doc: String, since: String?): Cloud.Got {
        call("get $doc"); val d = docs[doc] ?: return Cloud.Got(null, null, false, "{}")
        if (since == d.second) return Cloud.Got(null, d.second, true, "{}")
        return Cloud.Got(parseObject(d.first), d.second, false, """{"content":${d.first},"updatedAt":"${d.second}"}""")
    }
    override fun put(doc: String, content: JsonObject, base: String?): String? { call("put $doc"); if (conflicts > 0) { conflicts--; put(doc, this.doc(doc) ?: JsonObject(emptyMap())); return null }; if (docs[doc]?.second != base) return null; put(doc, content); return docs.getValue(doc).second }
    override fun refill(): Cloud.Asked { call("refill"); return asked }
    override fun job(after: String?): JsonObject { call("job"); return if (jobs.size > 1) jobs.removeFirst() else jobs.firstOrNull() ?: jsonOf("found" to false) }
    override fun history(): JsonArray { call("history"); return past }
}

/** Invented words, stories and days. Nothing here comes from a real account. */
object World {
    const val TODAY = "2026-12-22"
    val ctx: Context get() = ApplicationProvider.getApplicationContext()
    class Row(val word: String, val meaning: String, val example: String, val rank: Int)
    val sheet: List<Row> by lazy { javaClass.getResourceAsStream("/words.tsv")!!.bufferedReader().readLines().mapIndexed { i, l -> l.split('\t').let { Row(it[0], it[1], it[2], i + 1) } }.distinctBy { it.word } }
    val learning = listOf("письмо" to 4, "вопрос" to 3, "случай" to 3, "дорога" to 2, "улица" to 2, "искать" to 1, "вечер" to 1, "молчать" to 1, "помнить" to 0, "странный" to 0)
    val queued = listOf("площадь", "свет", "звонить", "тёплый")

    fun data(applied: List<String> = emptyList(), autoKnown: Boolean = false, need: Int = 5): JsonObject {
        val learn = learning.toMap()
        val rows = sheet.map { r ->
            val s = when { r.word in learn -> "learning"; r.word in queued -> "dont_know"; r.word == "американский" -> "ignored"; r.rank <= 420 -> "known"; else -> "new" }
            val reps = if (s == "learning") learn.getValue(r.word) else if (s == "known") 6 else 0; val iv = if (s == "known") 5 + r.rank % 60 else if (s == "learning") 1 else 0
            val next = when { s == "learning" -> if (reps == 4) Days.add(TODAY, 1) else TODAY; s == "known" -> Days.add(TODAY, if (r.rank % 53 == 0) 0 else 1 + r.rank % 40); else -> "" }
            JsonArray(listOf("w${r.rank}", r.word, r.meaning, r.rank, s, reps, if (r.rank % 97 == 0) 3 else 0, 2.5, iv, next, if (reps > 0) Days.add(TODAY, -iv) else "", "sheet", "", r.example,
                if (s == "dont_know") "2026-12-${10 + queued.indexOf(r.word)}T10:00:00.000Z" else "", if (s == "learning" || (s == "known" && r.rank % 9 == 0)) "2026-%02d-%02dT09:00:00.000Z".format(9 + r.rank % 3, 1 + r.rank % 27) else "",
                if (s == "known") "2026-%02d-%02dT09:00:00.000Z".format(if (r.rank % 9 == 0) 12 else 8, 1 + r.rank % 20) else "", if (s == "known" && r.rank % 4 == 0) "2026-12-%02dT09:00:00.000Z".format(1 + r.rank % 20) else "", if (s == "known") 9 else reps, r.rank % 7, 12).map { prim(it) })
        }
        val days = (1..34).filter { it !in setOf(9, 10, 17) }.associate { Days.add(TODAY, -it) to prim(listOf(8 + it * 7 % 19, it % 3, it % 2, 1, it % 5, if (it % 2 == 0) 1 else 0, 200, 0, 0, 0)) }
        return jsonOf("packed" to jsonOf("v" to 5, "k" to listOf("id", "word", "meaning", "rank", "status", "reps", "lapses", "easeFactor", "interval", "nextReview", "lastReviewed", "source", "notes", "exampleSentence", "queuedAt", "learningStartedAt", "firstKnownAt", "matureAt", "reviewCount", "storyHits", "daysToLearn"), "rows" to JsonArray(rows)),
            "kindleApplied" to JsonObject(applied.associateWith { prim("2026-12-22T00:00:00.000Z") }), "rules" to jsonOf("gradReps" to need, "learningCap" to 10, "readerBuffer" to 2, "readerAutoKnown" to autoKnown, "vocabLimit" to 1000), "activity" to jsonOf("web" to JsonObject(days)))
    }

    private val letter = Triple("Письмо из старого дома", "2026-12-21T08:00:00.000Z", """
Вечером Анна шла домой по тихой улице.|In the evening Anna was walking home along a quiet street.|"по тихой улице" — Dative singular after "по" meaning along; улица
Она думала о работе и о странном письме.|She was thinking about work and about a strange letter.|"о работе" — Prepositional singular after "о" meaning about; работа • "о странном письме" — Prepositional singular after "о"; adjective agrees with the noun
Письмо лежало на столе уже три дня.|The letter had been lying on the table for three days.|"на столе" — Prepositional singular after "на" for location; стол • "три дня" — Genitive singular after the number три
— Ты прочитала его? — спросил брат.|"Have you read it?" asked her brother.|"прочитала" — Past tense, feminine, perfective of читать
— Нет, у меня не было времени, — ответила Анна.|"No, I had no time," answered Anna.|"не было времени" — Genitive singular after negation; время
— Тогда давай откроем письмо вместе.|"Then let's open the letter together."|"откроем" — Future tense, first person plural, perfective of открыть
Брат сел рядом с сестрой и взял письмо.|Her brother sat down next to his sister and took the letter.|"с сестрой" — Instrumental singular after "с" meaning next to; сестра
В письме был только один вопрос.|In the letter there was only one question.|"в письме" — Prepositional singular after "в" for location; письмо
«Помните ли вы дом на старой площади?»|"Do you remember the house on the old square?"|"на старой площади" — Prepositional singular after "на" for location; площадь
Анна долго молчала.|Anna was silent for a long time.|"молчала" — Past tense, feminine, imperfective of молчать
Она помнила этот дом: там жила её бабушка.|She remembered that house: her grandmother used to live there.|"этот дом" — Accusative singular, demonstrative with the noun; дом
Утром они поехали в город.|In the morning they went to the city.|"в город" — Accusative singular after "в" for direction; город
Дорога была длинная, но погода стояла тёплая.|The road was long, but the weather was warm.|"была" — Past tense, feminine of быть
Старый дом стоял на том же месте.|The old house stood in the same place.|"на том же месте" — Prepositional singular after "на" for location; место
В окне горел свет.|A light was burning in the window.|"в окне" — Prepositional singular after "в" for location; окно
— Там кто-то есть, — тихо сказал брат.|"There is someone there," her brother said quietly.|"кто-то" — Indefinite pronoun, someone particular but unknown
Дверь открыла женщина с белыми волосами.|A woman with white hair opened the door.|"с белыми волосами" — Instrumental plural after "с"; волосы
— Я ждала вас, — сказала она. — Входите.|"I have been waiting for you," she said. "Come in."|"входите" — Imperative, plural or polite, imperfective of входить
На стене висела фотография: бабушка и эта женщина, совсем молодые.|On the wall hung a photograph: Grandmother and this woman, quite young.|"на стене" — Prepositional singular after "на" for location; стена
— Мы вместе учились в школе, — сказала женщина.|"We studied at school together," said the woman.|"учились" — Past tense, plural, reflexive verb учиться • "в школе" — Prepositional singular after "в" for location; школа
— Она просила меня сохранить для вас вот это.|"She asked me to keep this for you."|"для вас" — Genitive plural after "для" meaning for; вы
И она дала Анне маленький ключ.|And she gave Anna a small key.|"дала Анне" — Dative singular, indirect object; Анна
""")
    private val sea = Triple("Поезд к морю", "2026-12-20T08:00:00.000Z", """
Мой друг живёт в большом городе далеко от моря.|My friend lives in a big city far from the sea.|"в большом городе" — Prepositional singular after "в" for location; город • "от моря" — Genitive singular after "от"; море
Каждое лето он едет туда на поезде.|Every summer he goes there by train.|"на поезде" — Prepositional singular after "на" for transport; поезд
В этот раз он взял с собой только книгу и воду.|This time he took only a book and some water with him.|"книгу" — Accusative singular, direct object; книга
Рядом с ним сидел старый человек и смотрел в окно.|Next to him sat an old man looking out of the window.|"в окно" — Accusative singular after "в" for direction; окно
— Вы первый раз едете к морю? — спросил он.|"Is this your first time going to the sea?" he asked.|"к морю" — Dative singular after "к" meaning towards; море
— Нет, я езжу каждый год.|"No, I go every year."|"езжу" — Present tense, first person singular of ездить, multidirectional motion verb
— А я еду к сыну. Мы не говорили десять лет.|"And I am going to my son. We have not spoken for ten years."|"к сыну" — Dative singular after "к" meaning towards; сын • "десять лет" — Genitive plural after the number десять
Мой друг не знал, что сказать.|My friend did not know what to say.|"не знал" — Past tense, masculine of знать
Ночью поезд остановился на маленькой станции.|At night the train stopped at a small station.|"на маленькой станции" — Prepositional singular after "на" for location; станция
Старик вышел и долго искал телефон.|The old man got out and looked for a telephone for a long time.|"искал" — Past tense, masculine, imperfective of искать
Когда он вернулся, он улыбался.|When he came back, he was smiling.|"улыбался" — Past tense, masculine, reflexive verb улыбаться
— Сын сам позвонил мне, — сказал он. — Он ждёт меня утром.|"My son phoned me himself," he said. "He will be waiting for me in the morning."|"позвонил мне" — Dative singular, indirect object after звонить; я
""")
    private val cat = Triple("Кот, который любил музыку", "2026-12-12T08:00:00.000Z", """
В нашем доме живёт чёрный кот.|A black cat lives in our house.|"в нашем доме" — Prepositional singular after "в" for location; дом
Он любит музыку больше, чем рыбу.|He loves music more than fish.|"музыку" — Accusative singular, direct object; музыка
Каждый вечер сосед играет на гитаре, и кот приходит слушать.|Every evening the neighbour plays the guitar, and the cat comes to listen.|"на гитаре" — Prepositional singular after "на" with играть; гитара
Однажды сосед уехал, и стало тихо.|One day the neighbour left, and it became quiet.|"уехал" — Past tense, masculine, perfective of уехать
Кот сидел у двери и ждал.|The cat sat by the door and waited.|"у двери" — Genitive singular after "у"; дверь
Тогда я включил радио, и кот закрыл глаза.|Then I turned on the radio, and the cat closed his eyes.|"закрыл глаза" — Accusative plural, direct object; глаз
""")
    val names = mapOf("анна" to 1)

    fun story(id: String, s: Triple<String, String, String>, core: Core, forms: Forms): JsonObject {
        val l = s.third.trim().lines().map { it.split('|') }
        val o = TextMaker(core, forms).own(id, s.first, l.joinToString("\n") { it[0] }, s.second)
        val f = (o["f"].obj!! - names.keys).toMutableMap(); f["странном"] = prim(listOf("странный")); f["стало"] = prim(listOf("стать", "сталь"))
        return JsonObject((o - "p") + mapOf("s" to prim(l.map { jsonOf("ru" to it[0], "en" to it[1], "gr" to it[2]) }), "n" to prim(names.keys.toList()), "f" to JsonObject(f), "g" to jsonOf("гитара" to "guitar", "фотография" to "photograph"),
            "sum" to prim(listOf("по + Dative: moving along something", "в, на + Prepositional: where something is", "Past tense: -л, -ла, -ло, -ли")), "cov" to jsonOf("pct" to 96.2)))
    }
    fun reader(): JsonObject {
        val core = Core(object : Clock { override fun now() = "2026-12-22T00:00:00.000Z"; override fun today() = TODAY; override fun id() = "x" }); core.load(WordsDoc.of(data()))
        val forms = Forms { ctx.assets.open("russian/forms.bin") }
        return jsonOf("stories" to JsonArray(listOf(story("s-letter", letter, core, forms), story("s-sea", sea, core, forms), story("s-cat", cat, core, forms))), "done" to jsonOf("s-cat" to "2026-12-13T18:00:00.000Z"), "fix" to JsonObject(emptyMap()),
            "tags" to jsonOf("s-cat" to jsonOf("t" to listOf("животные", "easy"), "at" to "2026-12-13T18:00:00.000Z")))
    }

    fun cloud(autoKnown: Boolean = false) = FakeCloud().apply { put("data", data(autoKnown = autoKnown)); put("reader", reader()); put("kobox", jsonOf("ev" to JsonArray(emptyList()))) }
    var now = java.time.LocalDateTime.parse("${TODAY}T18:30:00").atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun rus(cloud: FakeCloud, key: String? = "test-key", back: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO, main: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Main.immediate, clear: Boolean = true): Rus {
        if (clear) { File(ctx.filesDir, "russian").deleteRecursively(); ctx.getSharedPreferences("russian", 0).edit().clear().commit(); File(ctx.noBackupFilesDir, "russian_key").delete() }
        return Rus(ctx, { key }, { cloud }, { "return \"00\"" }, { now }, main, back, { !cloud.offline })
    }
}
