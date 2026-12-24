package app.focusproject

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import app.focusproject.backup.BackupManager
import app.focusproject.calendar.CalendarSync
import app.focusproject.data.AppDatabase
import app.focusproject.data.Prefs
import app.focusproject.data.Repository
import app.focusproject.timer.TimerController
import app.focusproject.tts.Speaker
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.focusproject.power.Awake
import app.focusproject.power.Changes
import app.focusproject.power.Housekeeping
import app.focusproject.power.WorkLog
import app.focusproject.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FocusApp : Application(), androidx.work.Configuration.Provider {
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var prefs: Prefs; private set
    lateinit var db: AppDatabase; private set
    lateinit var repo: Repository; private set
    lateinit var backup: BackupManager; private set
    lateinit var calendar: CalendarSync; private set
    lateinit var speaker: Speaker; private set
    lateinit var timer: TimerController; private set
    lateinit var links: app.focusproject.notes.LinkPreviews; private set
    val life by lazy { app.focusproject.life.LifeStore(this) }
    val trashBox by lazy { app.focusproject.data.TrashBox(this) }
    val lifeIndex by lazy { app.focusproject.life.LifeIndex(this) }
    val lifeTalk by lazy { app.focusproject.life.LifeTalk(this) }
    val api by lazy { app.focusproject.api.ApiServer(this) }
    /** The one assistant conversation, shared by the app's pop-up and the floating bubble. */
    val assistantSession by lazy { app.focusproject.ai.AssistantSession(this, appScope) }
    val models by lazy { app.focusproject.voice.ModelStore(this, appScope) }
    val voices by lazy { app.focusproject.tts.VoiceStore(this) }
    val whisper by lazy { app.focusproject.voice.WhisperEngine(models) }
    val cloud by lazy { app.focusproject.cloud.CloudSync(this) }
    val drive by lazy { app.focusproject.backup.DriveSync(this) }
    val changes by lazy { Changes(this) }
    val workLog by lazy { WorkLog(this) }
    /** Last problem starting AI access, shown in Settings. */
    @Volatile var apiError: String? = null

    /** Break segments whose "break is over" alert was already shown in this process. */
    val breakOverAnnounced: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    /**
     * What was wrong with the database file that was put aside; the recovery page shows until a backup was chosen. The new
     * file is still empty then, so nothing may make a backup of it or sync it.
     */
    var startupProblem by mutableStateOf<String?>(null); private set
    private val damage by lazy { app.focusproject.data.Damage(this) }

    /** Says when something was written to one of [tables], at once and after each change. What listens then reads only the few rows it needs. */
    fun tables(vararg tables: String) = db.invalidationTracker.createFlow(*tables).conflate()

    /** Something was written: it is remembered for the next backup and index, and the widgets that show it are refreshed. */
    fun changed(vararg what: String) {
        changes.mark(*what)
        runCatching { Housekeeping.soon(this) }
        runCatching { WidgetUpdater.request(this, what.toSet()) }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        app.focusproject.power.Awake.start(this)
        prefs = Prefs(this)
        fun shared(currency: String) {
            app.focusproject.life.LifeLogic.firstDay = java.time.DayOfWeek.of(prefs.weekStart.coerceIn(1, 7))
            // Not chosen: the sign of the first wallet's currency.
            val sign = prefs.moneySign.ifBlank { app.focusproject.life.MoneyLook.sign(currency) }
            app.focusproject.life.LifeLogic.sign = if (sign == "none") "" else sign; app.focusproject.life.LifeLogic.lakhs = sign == "\u20B9"
        }
        shared("")
        app.focusproject.data.BreakReasons.init(prefs)
        BackupManager.preUpdateCopy(this, prefs)
        startupProblem = damage.putAside()
        db = AppDatabase.build(this) { damaged(it) }
        repo = Repository(db).also { r -> r.deviceId = prefs.deviceId; r.fsrsParams = { prefs.fsrsParams() } }
        repo.onRestoreOther = { trashBox.restore(it) }
        repo.pulse = object : Repository.Pulse {
            private val kept by lazy { getSharedPreferences("pulse", MODE_PRIVATE) }
            override fun last(session: String) = if (kept.getString("session", "") == session) kept.getLong("at", 0L) else 0L
            override fun beat(session: String, at: Long) = kept.edit().putString("session", session).putLong("at", at).apply()
        }
        backup = BackupManager(this, db, repo, prefs)
        calendar = CalendarSync(this, repo, prefs)
        speaker = Speaker(this, prefs, voices)
        timer = TimerController(this)
        links = app.focusproject.notes.LinkPreviews(this, db.dao())
        repo.onDataChanged = { name -> changed(*if (alsoNotes.containsMatchIn(name)) arrayOf(Changes.STUDY, Changes.NOTES) else arrayOf(Changes.STUDY)); if (name in ofLife) changed(Changes.LIFE); if (name.endsWith("Project")) WidgetUpdater.request(this, setOf(WidgetUpdater.LOOK)) }
        repo.onSegmentsChanged = { if (prefs.calendarId >= 0) calendar.requestSync() }

        app.focusproject.addons.AddOns.all.forEach { it.start(this) }

        createChannels()
        // Alarms and jobs for later. Setting them asks the phone's own services a dozen times, so not on the thread that draws.
        appScope.launch {
            Housekeeping.start(this@FocusApp)
            drive.schedule()
            cloud.schedule()
            app.focusproject.reminders.DueReminders.schedule(this@FocusApp)
            app.focusproject.life.LifeReminderService.schedule(this@FocusApp)
            WidgetUpdater.start(this@FocusApp)
        }
        appScope.launch {
            val currency = tables("life_items").map { db.life().firstCurrency().orEmpty() }.distinctUntilChanged()
            kotlinx.coroutines.flow.combine(currency, prefs.changes) { c, _ -> c }.collect { shared(it) }
        }
        app.focusproject.life.PlanAlarms.start(this)
        app.focusproject.life.WalletNotice.start(this)
        appScope.launch { runCatching { app.focusproject.ai.AiScheduler.ensureAdvice(this@FocusApp); app.focusproject.ai.AiScheduler.sync(this@FocusApp) } }

        appScope.launch {
            // Android starts Focus for an alarm, a widget or a job far more often than anyone opens it: only what those need happens here.
            timer.restoreAfterProcessStart()
            if (prefs.calendarId >= 0 && repo.dao.segmentsToSync().isNotEmpty()) calendar.requestSync()
            if (prefs.apiEnabled) app.focusproject.api.ApiService.sync(this@FocusApp)
        }
        // The first start of a new version: the file is read through and backed up, once the first page is drawn. (The raw file was put aside before it was opened.)
        if (prefs.lastVersionCode != BuildConfig.VERSION_CODE) appScope.launch {
            if (prefs.lastVersionCode != 0) Awake.calm()
            if (!healthy()) return@launch
            prefs.checkedAt = System.currentTimeMillis()
            if (prefs.lastVersionCode != 0) backup.backup(BackupManager.KIND_PRE_UPDATE)
            prefs.lastVersionCode = BuildConfig.VERSION_CODE
        }
        // Settings go into the Drive backup too. Only a real change counts, not the notes the jobs keep about themselves.
        appScope.launch { prefs.changes.drop(1).debounce(3_000).collect { runCatching { if (changes.settings(prefs.exportAll().toString())) WidgetUpdater.request(this@FocusApp, setOf(WidgetUpdater.LOOK)) } } }
        appScope.launch {
            var opened = false
            Awake.app.collectLatest { open ->
                if (open && damage.isFound) app.focusproject.data.Damage.startAgain(this@FocusApp)
                if (open) { if (!opened) { opened = true; firstScreen() } }
                else if (opened) { delay(1_200); appScope.launch { leftScreen() }; delay(5 * 60_000L); free() }
            }
        }
        if (prefs.bubble) app.focusproject.bubble.BubbleService.start(this)
        if (prefs.lifeBall) app.focusproject.bubble.LifeBallService.start(this)
    }

    /** Reads the whole database file once through. False when it is damaged: Focus then starts again with the recovery page. */
    suspend fun healthy(): Boolean {
        val problem = runCatching { backup.integrityCheck() }.getOrElse { it.message ?: "Database could not be opened" }
        if (problem != null) damaged(problem)
        return problem == null
    }

    /** Called from whatever was reading at that moment. Out of sight nothing is restarted: the file is put aside when Focus is next started or opened. */
    private fun damaged(what: String) {
        if (damage.isFound) return
        damage.found(what)
        if (Awake.app.value) android.os.Handler(android.os.Looper.getMainLooper()).post { app.focusproject.data.Damage.startAgain(this) }
    }

    /** A backup is in the new database now, or it is to stay empty: Focus goes on as always. */
    fun recovered() { damage.over(); startupProblem = null; changed(Changes.STUDY, Changes.NOTES, Changes.LIFE) }

    /** Focus is on screen for the first time since it was started: the heavier preparations, which no alarm or widget needs. */
    private fun firstScreen() {
        // The maths fonts, off the main thread, so the first formula draws without a pause.
        Thread({ runCatching { app.focusproject.ui.MathRender.init(this) } }, "math-fonts").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
        appScope.launch {
            if (startupProblem != null) return@launch
            runCatching { repo.convertCardsToFsrs() }
            if (prefs.shrinkFrom == 0L) prefs.shrinkFrom = System.currentTimeMillis()
            runCatching { app.focusproject.notes.Shrink.run { if (working.value.isEmpty()) tidy(this@FocusApp); if (prefs.shrinkQueue.isNotBlank()) goOn(this@FocusApp) } }
            if (!prefs.reviewTimeRepaired) runCatching { repo.repairReviewTimeProjects(); prefs.reviewTimeRepaired = true }
        }
        // Voice-note recordings that could not be written out yet: try now, and again whenever a Whisper model arrives.
        appScope.launch { models.changed.collect { runCatching { app.focusproject.notes.PendingTranscripts.run(this@FocusApp) } } }
    }

    /** Nobody sees Focus any more: what waited for that is done, and what it kept ready is let go. */
    private suspend fun leftScreen() {
        WidgetUpdater.flush(this)
        Housekeeping.left(this)
    }

    /** Android asks for memory back: pictures and voice models can be read again when they are needed. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) runCatching { free() }
    }

    fun free() {
        app.focusproject.ui.life.PictureCache.clear()
        links.clear()
        speaker.rest()
        appScope.launch { runCatching { whisper.rest() } }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_TIMER, "Running timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows the running focus session"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, "Timer alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Pomodoro transitions and reminders"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_API, "AI access", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Shown while an AI may connect to the app"
                setShowBadge(false)
            }
        )
    }

    companion object {
        const val CH_TIMER = "timer"
        const val CH_ALERTS = "alerts"
        const val CH_API = "api"
        /** Commands of the study side that put something of Life back: its widgets and its search index must hear of it. */
        private val ofLife = setOf("restore", "restoreLife", "restoreMoney", "restoreOther")
        /** Commands that change notes as well: the notes index has something to do after them. */
        private val alsoNotes = Regex("ote|^delete|^move|^sync|^cloud|^restore|^setToLearn", RegexOption.IGNORE_CASE)
    }
}
