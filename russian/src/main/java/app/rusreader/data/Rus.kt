package app.rusreader.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.rusreader.core.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.time.LocalDate

/**
 * Everything the Russian project knows and does. One per process. State is only touched on the main thread; files and the
 * network have their own. The phone never writes the word list or the stories: what you change goes to the outbox ([Outbox]).
 */
class Rus(
    val context: Context,
    /** A sync key Focus already has (its Kindle sync), so nothing needs unlocking twice. */
    private val given: () -> String? = { null },
    private val cloudFor: (String) -> Cloud = { HttpCloud(it) },
    private val fetch: (String) -> String = { HttpCloud.page(it) },
    val nowMs: () -> Long = { System.currentTimeMillis() },
    private val main: CoroutineDispatcher = Dispatchers.Main.immediate,
    internal val back: CoroutineDispatcher = Dispatchers.IO,
    /** For tests: whether there is a network, given that it must be an unmetered one. */
    private val net: ((Boolean) -> Boolean)? = null,
) {
    val scope = CoroutineScope(SupervisorJob() + main)
    @OptIn(ExperimentalCoroutinesApi::class)
    private val disk = back.limitedParallelism(1)

    val look = Look(context)
    private val key = Key(context)
    val box = Box(File(context.filesDir, "russian"))
    val forms = Forms { context.assets.open("russian/forms.bin") }
    val log = Log(nowMs)
    val voice by lazy { RussianVoice(context, look) }
    /** What a screen is in the middle of (a sitting of cards), so turning the phone does not end it. */
    val kept = androidx.compose.runtime.mutableStateMapOf<String, Any>()

    private var lastMs = 0L
    private var count = 0
    val core = Core(object : Clock {
        override fun now(): String { lastMs = maxOf(lastMs + 1, nowMs()); return Days.iso(lastMs) }
        override fun today(): String = this@Rus.today()
        override fun id() = "a${look.device}-${nowMs().toString(36)}-${(count++).toString(36)}${('a'..'z').random()}"
    })
    fun today(): String = java.time.Instant.ofEpochMilli(nowMs()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()

    private val _tick = MutableStateFlow(0L)
    /** Moves whenever words, stories, cards or settings changed. */
    val tick: StateFlow<Long> = _tick
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready
    private val _shelf = MutableStateFlow<Map<String, ShelfItem>>(emptyMap())
    val shelf: StateFlow<Map<String, ShelfItem>> = _shelf
    private val _studies = MutableStateFlow<Map<String, Study>>(emptyMap())
    val studies: StateFlow<Map<String, Study>> = _studies
    private val _notes = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Your own notes to words, by dictionary word. */
    val notes: StateFlow<Map<String, String>> = _notes
    private val _days = MutableStateFlow<Map<String, Progress.LocalDay>>(emptyMap())
    val days: StateFlow<Map<String, Progress.LocalDay>> = _days
    /** A page asked for from outside: a notification or a link. */
    val asked = MutableStateFlow<String?>(null)
    /** Short messages for the person. */
    class Said(val text: String, val undo: (() -> Unit)? = null)
    val say = MutableStateFlow<Said?>(null)
    fun tell(text: String, undo: (() -> Unit)? = null) { say.value = Said(text, undo) }

    // ---- the key ----
    val syncKey: String? get() = key.own.ifBlank { given()?.trim().orEmpty() }.ifBlank { null }
    val keyIsGiven get() = key.own.isBlank() && syncKey != null
    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked
    fun checkKey() { _locked.value = syncKey == null }

    /** Opens the website's key vault with the PIN and keeps the sync key only. */
    suspend fun unlock(pin: String) {
        val found = withContext(back) {
            val file = try { fetch(HttpCloud.VAULT) } catch (e: RrError) { throw if (e.code.startsWith("RR-NET")) e else RrError("RR-PIN-03", e.line) }
            Vault.syncKey(file, pin)
        }
        key.own = found; checkKey(); log.add("unlocked with the PIN")
    }
    fun useKey(token: String) { key.own = token; checkKey() }
    fun lock() { key.own = ""; checkKey() }
    private fun cloud(): Cloud = cloudFor(syncKey ?: throw RrError("RR-KEY-00"))

    // ---- files ----
    private val outbox = File(box.keep, "outbox.json")
    private val shelfFile = File(box.keep, "shelf.json")
    private val mine = File(box.keep, "mine.json")
    private val data = File(box.cloud, "data.json")
    private val reader = File(box.cloud, "reader.json")
    private var stamps = HashMap<String, String>()
    private val loaded = CompletableDeferred<Unit>()

    /** Reads the phone's copy. Called once; [ready] turns true when it is in place. */
    fun start() = scope.launch {
        checkKey()
        class Read(val words: WordsDoc, val doc: ReaderDoc, val out: JsonObject?, val shelf: Map<String, ShelfItem>, val mine: JsonObject?)
        val r = withContext(back) {
            fun doc(f: File, name: String): JsonObject? = box.read(f)?.let { t -> parseObject(t).also { if (it == null) { box.aside(f); log.add(RrError("RR-LOAD-01", f.name).line) } } }?.also { o -> o["updatedAt"].str?.let { stamps[name] = it } }?.get("content").obj
            fun own(f: File): JsonObject? = box.read(f)?.let { t -> parseObject(t).also { if (it == null) { box.aside(f); log.add(RrError("RR-LOAD-01", f.name).line) } } }
            Read(WordsDoc.of(doc(data, "data")), ReaderDoc.of(doc(reader, "reader")), own(outbox), readShelf(own(shelfFile)), own(mine))
        }
        onCloud.clear(); onCloud += r.out?.get("up").arr.orEmpty().mapNotNull { it.str }
        core.load(r.words, r.doc, Outbox.of(r.out))
        _shelf.value = r.shelf; readMine(r.mine)
        moved(); _ready.value = true; loaded.complete(Unit)
        log.add("opened: ${r.words.words.size} words, ${r.doc.stories.size} stories, ${core.pending} changes waiting")
    }
    suspend fun awaitReady() = loaded.await()

    /**
     * After a backup was put into [Box.keep]: what it has and this phone does not is taken over. Where both have something,
     * the phone's stays, and nothing is thrown away.
     */
    suspend fun takeBack() {
        awaitReady()
        val (ev, sh, my) = withContext(disk) { listOf(outbox, shelfFile, mine).map { f -> box.read(f)?.let(::parseObject) } }
        val was = _shelf.value; val st = _studies.value; val no = _notes.value; val da = _days.value
        readMine(my)
        _studies.update { it + st }; _notes.update { it + no }
        _days.update { b -> (b.keys + da.keys).associateWith { d -> Progress.LocalDay(maxOf(b[d]?.seconds ?: 0, da[d]?.seconds ?: 0), maxOf(b[d]?.grammar ?: 0, da[d]?.grammar ?: 0)) } }
        _shelf.value = readShelf(sh) + was.mapValues { (id, i) -> readShelf(sh)[id]?.let { b -> i.copy(done = i.done.ifEmpty { b.done }, pos = if (i.done.isEmpty() && b.done.isEmpty() && i.pos == 0) b.pos else i.pos, tags = i.tags.ifEmpty { b.tags }) } ?: i }
        core.load(events = Outbox.prune(Outbox.merge(core.events, Outbox.of(ev)), core.words.applied, nowMs()))
        saveEvents(); saveShelf(); saveMine(); moved()
    }

    private fun moved() { _tick.value++ }

    private fun save(f: File, text: () -> String) = scope.launch(disk) {
        // Backups copy a file again only when its length changed, so the length moves with time.
        try { box.write(f, text() + " ".repeat((nowMs() / 1000 % 97).toInt())); told() } catch (t: Exception) { val e = RrError("RR-SAVE-01", "${f.name}: $t"); log.add(e.line); withContext(main) { tell(e.message) } }
    }
    /** "up": which of them the cloud has already. */
    private fun saveEvents() { val ev = core.events; val up = ev.map { it.id }.filter { it in onCloud }; save(outbox) { jsonOf("v" to 1, "ev" to ev.map { it.json }, "up" to up).toString() } }
    private fun saveShelf() { val s = _shelf.value; save(shelfFile) { jsonOf("v" to 1, "stories" to JsonObject(s.mapValues { (_, i) ->
        jsonOf("t" to i.title, "c" to i.created, "w" to i.words, "d" to i.done.ifEmpty { null }, "p" to i.pos.takeIf { it > 0 }, "o" to i.opened.ifEmpty { null }, "tags" to i.tags.ifEmpty { null })
    })).toString() } }
    private fun readShelf(o: JsonObject?): Map<String, ShelfItem> = o?.get("stories").obj.orEmpty().mapValues { (id, e) -> val s = e.obj
        ShelfItem(id, s?.get("t").str ?: "Story", s?.get("c").str.orEmpty(), s?.get("w").num?.toInt() ?: 0, s?.get("d").str.orEmpty(), s?.get("p").num?.toInt() ?: 0, s?.get("o").str.orEmpty(), s?.get("tags").arr.orEmpty().mapNotNull { it.str }) }

    private fun saveMine() {
        val st = _studies.value; val n = _notes.value; val d = _days.value
        save(mine) { jsonOf("v" to 1,
            "grammar" to JsonObject(st.mapValues { (_, s) -> jsonOf("s" to s.state.name, "since" to s.since, "done" to s.done, "note" to s.note, "right" to s.right, "wrong" to s.wrong, "row" to s.row, "title" to s.title, "group" to s.group) }),
            "notes" to JsonObject(n.mapValues { prim(it.value) }), "days" to JsonObject(d.mapValues { (_, x) -> jsonOf("s" to x.seconds, "g" to x.grammar) })).toString() }
    }
    private fun readMine(o: JsonObject?) {
        _studies.value = o?.get("grammar").obj.orEmpty().mapValues { (id, e) -> val s = e.obj
            Study(id, Study.State.entries.firstOrNull { it.name == s?.get("s").str } ?: Study.State.NONE, s?.get("since").str.orEmpty(), s?.get("done").str.orEmpty(), s?.get("note").str.orEmpty(),
                s?.get("right").num?.toInt() ?: 0, s?.get("wrong").num?.toInt() ?: 0, s?.get("row").num?.toInt() ?: 0, s?.get("title").str.orEmpty(), s?.get("group").str.orEmpty()) }
        _notes.value = o?.get("notes").obj.orEmpty().mapNotNull { (k, v) -> v.str?.let { k to it } }.toMap()
        _days.value = o?.get("days").obj.orEmpty().mapValues { (_, e) -> Progress.LocalDay(e.obj?.get("s").num?.toInt() ?: 0, e.obj?.get("g").num?.toInt() ?: 0) }
    }

    // ---- what you do ----
    /** Runs a change of the core and keeps it: on the phone at once, in the cloud a little later. */
    fun <T> change(f: Core.() -> T): T { val before = core.version; val r = core.f(); if (core.version != before) { moved(); saveEvents(); soon() }; return r }

    private val onCloud = HashSet<String>()
    private val leaving = HashSet<String>()
    /** Went out with a sync that broke off: they may or may not have arrived. */
    private val doubtful = HashSet<String>()
    fun canUndo(e: Event) = e.id !in onCloud && e.id !in leaving && e.id !in doubtful
    /** Takes a change back. True when it had not left the phone yet. */
    fun undo(e: Event): Boolean = canUndo(e) && change { undo(e) }
    /** Makes words new again that a page turn made known. Those that were sent already are changed once more. */
    fun setBack(evs: List<Event>) = evs.forEach { if (!undo(it)) change { setStatus(it.s("l"), Status.NEW) } }
    val unsent get() = core.events.count { it.id !in onCloud }

    fun setNote(lemma: String, text: String) { _notes.update { if (text.isBlank()) it - lemma else it + (lemma to text.trim()) }; saveMine() }
    fun study(id: String, f: (Study) -> Study) { _studies.update { it + (id to f(it[id] ?: Study(id))) }; saveMine() }
    fun forgetStudy(id: String) { _studies.update { it - id }; saveMine() }
    fun addTopic(title: String, note: String, group: String = "Your topics"): String {
        val id = "own-" + nowMs().toString(36); study(id) { it.copy(title = title.trim(), note = note.trim(), group = group, state = Study.State.STUDYING, since = today()) }; return id
    }
    private fun day(f: (Progress.LocalDay) -> Progress.LocalDay) { val d = today(); _days.update { it + (d to f(it[d] ?: Progress.LocalDay())) }; saveMine() }
    fun read(seconds: Int) { if (seconds > 0) day { Progress.LocalDay(it.seconds + seconds, it.grammar) } }
    fun practised(id: String, right: Boolean) {
        study(id) { it.copy(right = it.right + if (right) 1 else 0, wrong = it.wrong + if (right) 0 else 1, row = if (right) (it.row + 1).coerceAtMost(10) else (it.row - 2).coerceAtLeast(0)) }
        day { Progress.LocalDay(it.seconds, it.grammar + 1) }
    }

    /** Stories brought from the cloud's history have no known day of reading, so no day counts them. */
    fun progress() = Progress(core, _days.value, _shelf.value.values.filter { !it.id.startsWith(Story.PAST) }.map { it.done }.filter { it.isNotEmpty() } + core.reader.done.filterKeys { it !in _shelf.value }.values, today())

    // ---- stories ----
    private val open = object : LinkedHashMap<String, Story>(8, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Story>) = size > 24 }

    /** A story from the cloud's copy or, when the cloud no longer has it, from the phone's own. */
    suspend fun story(id: String): Story? = core.reader.stories.firstOrNull { it.id == id } ?: open[id] ?: withContext(back) { box.read(box.story(id))?.let { parseObject(it) }?.let(Story::of) }?.also { open[id] = it }
    /** Every story on the phone, for examples and practice. */
    suspend fun allStories(): List<Story> { val now = core.reader.stories; val have = now.map { it.id }.toSet(); return now + _shelf.value.keys.filter { it !in have }.mapNotNull { story(it) } }

    fun shelve(id: String, f: (ShelfItem) -> ShelfItem) { val i = _shelf.value[id] ?: return; val n = f(i); if (n != i) { _shelf.update { it + (id to n) }; saveShelf() } }
    fun finished(id: String) {
        val at = Days.iso(nowMs())
        shelve(id) { it.copy(done = it.done.ifEmpty { at }, pos = 0) }
        if (_shelf.value[id]?.local != true) change { markDone(id) }
    }
    fun setTags(id: String, tags: List<String>) {
        if (_shelf.value[id]?.local == true) { shelve(id) { it.copy(tags = tags.mapNotNull(Core::cleanTag).distinct().take(12).sorted()) }; _tick.value++ } else change { setTags(id, tags) }
    }
    /** The story to go on with: the one left half-read, else the oldest unread one. */
    fun next(after: String? = null): ShelfItem? {
        val s = _shelf.value; val waiting = core.unread().mapNotNull { s[it.id] }.filter { it.id != after }
        return s.values.filter { it.pos > 0 && it.id != after && !Shelf.isDone(core, it) }.maxByOrNull { it.opened } ?: waiting.firstOrNull()
    }

    /** A text of your own that is being written or was handed over. Kept here: Android's saved state is too small for a chapter. */
    class Draft { var title by androidx.compose.runtime.mutableStateOf(""); var text by androidx.compose.runtime.mutableStateOf("") }
    val draft = Draft()
    /** Text from another app. The page to open for it: the word's own, or a text to read; null when it is not Russian. */
    fun take(text: String, title: String = ""): String? {
        val w = Ru.tokenize(text); if (w.isEmpty() || !Ru.speaks(text)) return null
        if (w.size == 1) return "find/" + Ru.norm(w[0].form)
        draft.title = title.trim(); draft.text = text.trim(); return "addtext"
    }
    suspend fun lemmaOf(form: String): String { awaitReady(); return withContext(back) { TextMaker(core, forms).lemma(form) } }

    /** What waits, in a few words: "15 cards due, 2 stories to read". Empty when nothing does. */
    fun waiting(): String { val due = core.deck(Core.Deck.DUE).size; val ready = core.unread().size
        return listOfNotNull(if (due > 0) many(due, "card", "cards") + " due" else null, if (ready > 0) many(ready, "story", "stories") + " to read" else null).joinToString(", ") }

    suspend fun addText(title: String, text: String): String {
        val id = Story.OWN + nowMs().toString(36)
        val o = withContext(back) { TextMaker(core, forms).own(id, title, text, Days.iso(nowMs())) }
        keepStory(o); return id
    }
    private suspend fun keepStory(o: JsonObject) {
        val s = Story.of(o) ?: return
        withContext(back) { box.write(box.story(s.id), o.toString()) }
        open[s.id] = s
        _shelf.update { it + (s.id to (it[s.id]?.copy(title = s.title, words = s.words) ?: ShelfItem(s.id, s.title, s.created, s.words))) }; saveShelf()
    }
    /** Takes a text of your own off the shelf. Stories of Rus Reader are never removed. */
    fun removeText(id: String) { if (id.startsWith(Story.OWN)) { _shelf.update { it - id }; open.remove(id); saveShelf(); scope.launch(disk) { box.story(id).delete() } } }

    /** Brings the stories of the cloud's history that this phone does not have. Returns how many came. */
    suspend fun pastStories(): Int {
        val rows = withContext(back) { cloud().history() }
        val have = _shelf.value.values.toList(); val maker = TextMaker(core, forms); var n = 0
        for (r in rows) {
            val o = withContext(back) { r.obj?.let { maker.past(it) } } ?: continue
            val id = o["id"].str!!; val t = Ru.norm(o["title"].str); val at = Days.ms(o["createdAt"].str) ?: 0
            // The same story may be here already under the reader's own name.
            if (have.any { it.id == id || (Ru.norm(it.title) == t && kotlin.math.abs((Days.ms(it.created) ?: 0) - at) < 3 * 3_600_000L) }) continue
            keepStory(o); shelve(id) { it.copy(done = it.done.ifEmpty { it.created }) }; n++
        }
        log.add("history: ${rows.size} in the cloud, $n new here")
        return n
    }

    // ---- sync ----
    class SyncState(val busy: Boolean = false, val at: Long = 0, val error: RrError? = null)
    class Result(val sent: Int, val pending: Int, val unread: Int, val fresh: List<String>)
    private val _sync = MutableStateFlow(SyncState(at = look.lastSync))
    val sync: StateFlow<SyncState> = _sync
    private val one = Mutex()

    /** Sends your changes and brings words, stories and settings. Only what changed since the last time is downloaded. */
    suspend fun syncNow(words: Boolean = true): Result = one.withLock {
        awaitReady()
        _sync.value = SyncState(true, look.lastSync)
        try {
            val c = cloud(); var step = "words"
            var wordsDoc: WordsDoc? = null; var readerDoc: ReaderDoc? = null
            val sent = try {
                withContext(back) {
                    fun bring(name: String, f: File): JsonObject? {
                        val got = c.get(name, stamps[name].takeIf { f.isFile })
                        if (got.unchanged || got.content == null) return null
                        // An empty word list is never the truth; the one here stays.
                        if (name == "data" && WordsDoc.of(got.content).also { wordsDoc = it }.words.isEmpty()) { wordsDoc = null; return null }
                        box.write(f, got.text); got.updatedAt?.let { stamps[name] = it } ?: stamps.remove(name)
                        return got.content
                    }
                    if (words) bring("data", data)
                    step = "stories"
                    bring("reader", reader)?.let { readerDoc = ReaderDoc.of(it) }
                }
                step = "outbox"
                val going = core.events; leaving += going.map { it.id }
                val applied = (wordsDoc ?: core.words).applied
                withContext(back) { Outbox.exchange(c, going, applied, nowMs()) }
            } catch (t: Exception) {
                doubtful += leaving
                // What did arrive is on the disk and counts as seen, so it has to be shown now: the next sync would say "unchanged".
                if (wordsDoc != null || readerDoc != null) { core.load(wordsDoc ?: core.words, readerDoc ?: core.reader, core.events); if (readerDoc != null) shelveCloud(); moved() }
                if (t is kotlinx.coroutines.CancellationException) throw t; throw RrError.of(t).also { it.step = step }
            } finally { leaving.clear() }
            onCloud.clear(); onCloud += sent.events.map { it.id }; doubtful.clear()
            val w = wordsDoc ?: core.words
            // Taps made while the request was on its way stay in.
            core.load(w, readerDoc ?: core.reader, Outbox.prune(Outbox.merge(core.events, sent.events), w.applied, nowMs()))
            saveEvents()
            val fresh = shelveCloud()
            moved()
            look.lastSync = nowMs(); look.lastProblem = ""
            _sync.value = SyncState(false, look.lastSync)
            // The connection is back: a story that could not be asked for no longer says otherwise, and one being made is found again.
            if (_making.value?.error?.code?.startsWith("RR-NET") == true) { _making.value = null; scope.launch { look() } }
            log.add("synced: ${sent.new} sent, ${core.pending} waiting for the word list, ${core.unread().size} stories ready" + (if (wordsDoc != null) ", new word list" else "") + (if (fresh.isNotEmpty()) ", ${fresh.size} new stories" else ""))
            Result(sent.new, core.pending, core.unread().size, fresh)
        } catch (t: Exception) {
            _sync.value = SyncState(false, look.lastSync, (t as? RrError))
            if (t is kotlinx.coroutines.CancellationException) throw t
            val e = RrError.of(t); look.lastProblem = e.line; log.add(e.line); _sync.value = SyncState(false, look.lastSync, e); throw e
        }
    }

    /** Puts the cloud's stories on the shelf, where they stay when the cloud lets go of them. Returns the new ones. */
    private suspend fun shelveCloud(): List<String> {
        val list = core.reader.stories
        withContext(back) { for (st in list) { val f = box.story(st.id); val t = st.raw.toString(); if (!f.isFile || f.length() != t.toByteArray().size.toLong()) box.write(f, t) } }
        // Read only now: something may have been opened, added or removed meanwhile.
        val s = HashMap(_shelf.value); val fresh = list.map { it.id }.filter { it !in s }
        for (st in list) s[st.id] = (s[st.id] ?: ShelfItem(st.id, st.title, st.created)).copy(title = st.title, created = st.created, words = st.words)
        // Finished on another device.
        s.replaceAll { id, i -> if (i.done.isEmpty() && !i.local) core.isDone(id)?.let { i.copy(done = it, pos = 0) } ?: i else i }
        _shelf.value = s; saveShelf()
        return fresh
    }

    private var waiting: Job? = null
    /** A sync a minute after the last change, so a run of taps goes out together. */
    private fun soon() {
        waiting?.cancel()
        if (!look.autoSync || syncKey == null) return
        waiting = scope.launch { delay(60_000); quietly() }
    }
    /** Syncs when there is a network it may use; problems only go into the log. */
    suspend fun quietly(): Result? = if (syncKey == null || !online()) null else runCatching { syncNow() }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }
    /** The sync button: says how it went. */
    fun syncByHand() { if (syncKey == null || sync.value.busy) return; scope.launch {
        if (!onlineAtAll()) { tell(RrError("RR-NET-01").message); return@launch }
        try { val r = syncNow(); tell(if (r.fresh.isNotEmpty()) many(r.fresh.size, "new story", "new stories") + " to read" else "Synced. " + many(r.unread, "story", "stories") + " to read") }
        catch (e: RrError) { tell(e.message) }
    } }
    private fun many(n: Int, one: String, more: String) = "$n ${if (n == 1) one else more}"
    fun onlineAtAll(): Boolean { net?.let { return it(false) }; val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true; return cm.getNetworkCapabilities(cm.activeNetwork ?: return false)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }

    private var day = ""
    /** Which cards are due changes at midnight, also when the app was left open. */
    fun newDay() { val d = today(); if (d != day) { val first = day.isEmpty(); day = d; if (!first) moved() } }

    /** Opening the project, or coming back to it: a sync unless one ran in the last ten minutes. */
    fun onOpen() { checkKey(); if (look.autoSync && nowMs() - look.lastSync !in 0 until 10 * 60_000L) scope.launch { awaitReady(); quietly(); look() } else scope.launch { awaitReady(); look() } }
    /** Leaving it: what is still here is sent by a job of its own, also when the app is closed. */
    fun onLeave() { if (look.autoSync && syncKey != null && unsent > 0) Jobs.sendSoon(context, look.wifiOnly) }

    fun online(): Boolean {
        net?.let { return it(look.wifiOnly) }
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val c = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && (!look.wifiOnly || c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
    }

    // ---- making a story ----
    /** A story being made. [ready]: the id of the new story once it is here. */
    class Making(val started: Long, val stage: JobStage, val quiet: Boolean, val ready: String? = null, val error: RrError? = null, val nothing: Boolean = false) {
        val over get() = ready != null || error != null || nothing
    }
    private val _making = MutableStateFlow<Making?>(null)
    val making: StateFlow<Making?> = _making
    private var watch: Job? = null
    fun dismissMaking() { if (_making.value?.over == true) _making.value = null }

    /** Asks for a story, or goes back to watching one that is already being made. */
    fun makeStory(quiet: Boolean = false) {
        if (watch?.isActive == true) { if (!quiet) _making.update { m -> m?.let { Making(it.started, it.stage, false, it.ready, it.error, it.nothing) } }; return }
        watch = scope.launch {
            awaitReady()
            _making.value = Making(nowMs(), JobStage("Asking GitHub to start the story job"), quiet)
            try {
                val c = cloud()
                val running = withContext(back) { runCatching { c.job(null) }.getOrNull() }
                if (running?.get("found").bool == true && running?.get("status").str != "completed") return@launch follow(c, quiet, running!!["createdAt"].str ?: Days.iso(nowMs()), running)
                val asked = nowMs()
                val a = withContext(back) { c.refill() }
                if (!a.ok) throw RrError.github(a.status, a.message)
                log.add("asked for a story" + if (a.running) " (one is already being made)" else "")
                follow(c, quiet, Days.iso(asked), null)
            } catch (t: Exception) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                val e = RrError.of(t); log.add(e.line); _making.value = if (quiet) null else Making(nowMs(), JobStage("Stopped"), false, error = e)
            }
        }
    }

    /** If a story is being made right now, shows it. */
    private suspend fun look() {
        if (watch?.isActive == true || syncKey == null || !online()) return
        val c = runCatching { cloud() }.getOrNull() ?: return
        val js = withContext(back) { runCatching { c.job(null) }.getOrNull() } ?: return
        if (js["found"].bool == true && js["status"].str != "completed" && watch?.isActive != true) watch = scope.launch { runCatching { follow(c, true, js["createdAt"].str ?: Days.iso(nowMs()), js) } }
    }

    internal var firstLook = 5_000L
    internal var everyLook = 10_000L

    private suspend fun follow(c: Cloud, quiet: Boolean, after: String, now: JsonObject?) {
        val known = core.reader.stories.map { it.id }.toSet() + _shelf.value.keys
        var js = now; var started = nowMs(); var fails = 0
        if (js == null) delay(firstLook)
        while (true) {
            if (js == null) js = withContext(back) { try { c.job(after) } catch (e: Exception) { if (++fails >= 4) throw e; null } }
            if (js != null) {
                fails = 0
                js["runAge"].num?.let { started = nowMs() - (it * 1000).toLong() }
                val s = JobStage.of(js); val hush = _making.value?.quiet ?: quiet
                when (s.end) {
                    null -> _making.value = Making(started, s, hush)
                    JobStage.End.FAILED -> throw RrError("RR-GH-JOB", "run ${js["id"].num?.toLong()}: ${js["conclusion"].str}")
                    JobStage.End.NO_PIN -> throw RrError("RR-GH-PIN")
                    JobStage.End.OK -> {
                        syncNow()
                        val new = core.unread().firstOrNull { it.id !in known }
                        log.add("the story job finished" + if (new == null) ", no new story was kept" else "")
                        _making.value = if (new == null && hush) null else Making(started, s, hush, ready = new?.id, nothing = new == null)
                        if (new != null && look.tellReady && !_seen) Notices.storyReady(context, new.title)
                        return
                    }
                }
            }
            if (nowMs() - started > 30 * 60_000) throw RrError("RR-GH-SLOW")
            delay(everyLook); js = null
        }
    }

    /** The Russian project is on screen; then no notification is needed. */
    var _seen = false

    /** After a story: when fewer are ready than wanted, one is asked for quietly. */
    fun topUp() { if (look.askMore && syncKey != null && online() && core.unread().size < core.int("readerBuffer")) makeStory(quiet = true) }

    companion object {
        @SuppressLint("StaticFieldLeak") private var the: Rus? = null
        private var key: () -> String? = { null }
        /** How Focus is opened at a page of the Russian project; set by [install]. */
        var opener: (Context, String) -> android.content.Intent? = { c, _ -> c.packageManager.getLaunchIntentForPackage(c.packageName) }

        private var told: () -> Unit = {}
        /** [saved] is called when something that belongs in a backup was written. */
        fun install(givenKey: () -> String?, open: (Context, String) -> android.content.Intent?, saved: () -> Unit = {}) { the = null; key = givenKey; opener = open; told = saved }
        /** Whether it was on screen when the app was last used; does not start anything. */
        fun wasOpen(c: Context) = Look(c).showing

        @Synchronized fun get(ctx: Context): Rus = the ?: Rus(ctx.applicationContext, key).also { the = it; it.start(); Jobs.plan(it.context, it.look, again = false) }
        /** For tests. */
        @Synchronized fun put(r: Rus?) { the = r }
        val running: Rus? get() = the
    }
}

/** The last few hundred things that happened, to share when something is wrong. No words, keys or texts. */
class Log(private val now: () -> Long) {
    private val lines = ArrayDeque<String>()
    @Synchronized fun add(s: String) { lines += Days.iso(now()).take(19).replace('T', ' ') + "  " + s; while (lines.size > 400) lines.removeFirst() }
    @Synchronized fun text(): String = lines.joinToString("\n")
}
