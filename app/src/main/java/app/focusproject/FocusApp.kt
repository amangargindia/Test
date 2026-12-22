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
import kotlinx.coroutines.CoroutineScope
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
    val api by lazy { app.focusproject.api.ApiServer(this) }
    /** The one assistant conversation, shared by the app's pop-up and the floating bubble. */
    val assistantSession by lazy { app.focusproject.ai.AssistantSession(this, appScope) }
    val models by lazy { app.focusproject.voice.ModelStore(this, appScope) }
    val voices by lazy { app.focusproject.tts.VoiceStore(this) }
    val whisper by lazy { app.focusproject.voice.WhisperEngine(models) }
    val cloud by lazy { app.focusproject.cloud.CloudSync(this) }
    val drive by lazy { app.focusproject.backup.DriveSync(this) }
    /** Last problem starting AI access, shown in Settings. */
    @Volatile var apiError: String? = null

    /** Break segments whose "break is over" alert was already shown in this process. */
    val breakOverAnnounced: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    /** Set when the startup check finds a problem; the UI then shows the recovery screen. */
    @Volatile var startupProblem: String? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        fun shared(items: List<app.focusproject.data.LifeItem>) {
            app.focusproject.life.LifeLogic.firstDay = java.time.DayOfWeek.of(prefs.weekStart.coerceIn(1, 7))
            // Not chosen: the sign of the first wallet's currency.
            val sign = prefs.moneySign.ifBlank { app.focusproject.life.MoneyLook.sign(items.firstOrNull { it.kind == app.focusproject.data.LifeKind.WALLET }?.extra.orEmpty()) }
            app.focusproject.life.LifeLogic.sign = if (sign == "none") "" else sign; app.focusproject.life.LifeLogic.lakhs = sign == "\u20B9"
        }
        shared(emptyList())
        app.focusproject.data.BreakReasons.init(prefs)
        BackupManager.preUpdateCopy(this, prefs)
        db = AppDatabase.build(this)
        repo = Repository(db).also { r -> r.deviceId = prefs.deviceId; r.fsrsParams = { prefs.fsrsParams() } }
        repo.onRestoreOther = { trashBox.restore(it) }
        backup = BackupManager(this, db, repo, prefs)
        calendar = CalendarSync(this, repo, prefs)
        speaker = Speaker(this, prefs, voices)
        timer = TimerController(this)
        links = app.focusproject.notes.LinkPreviews(this, db.dao())
        // Load the maths fonts early, off the main thread, so the first formula draws without a pause.
        Thread({ runCatching { app.focusproject.ui.MathRender.init(this) } }, "math-fonts").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()

        repo.onDataChanged = { backup.requestSoon(); app.focusproject.widget.WidgetUpdater.request(this); app.focusproject.ai.NoteIndex.schedule(this) }
        repo.onSegmentsChanged = { calendar.requestSync() }

        createChannels()
        backup.schedulePeriodic()
        drive.schedule()
        cloud.schedule()
        app.focusproject.reminders.DueReminders.schedule(this)
        app.focusproject.life.LifeReminderService.schedule(this)
        appScope.launch { kotlinx.coroutines.flow.combine(life.items, prefs.changes) { i, _ -> i }.collect { shared(it) } }
        app.focusproject.life.PlanAlarms.start(this)
        app.focusproject.life.WalletNotice.start(this)
        appScope.launch { runCatching { app.focusproject.ai.AiScheduler.ensureAdvice(this@FocusApp); app.focusproject.ai.AiScheduler.sync(this@FocusApp) } }

        appScope.launch {
            val versionChanged = prefs.lastVersionCode != BuildConfig.VERSION_CODE
            val problem = runCatching { backup.integrityCheck() }.getOrElse { it.message ?: "Database could not be opened" }
            if (problem != null) {
                startupProblem = problem
                return@launch
            }
            if (versionChanged && prefs.lastVersionCode != 0) backup.backup(BackupManager.KIND_PRE_UPDATE)
            prefs.lastVersionCode = BuildConfig.VERSION_CODE
            timer.restoreAfterProcessStart()
            runCatching { repo.convertCardsToFsrs() }
            if (!prefs.reviewTimeRepaired) runCatching { repo.repairReviewTimeProjects(); prefs.reviewTimeRepaired = true }
            calendar.requestSync()
            if (prefs.apiEnabled) app.focusproject.api.ApiService.sync(this@FocusApp)
        }
        // Voice-note recordings that could not be written out yet: try now, and again whenever a Whisper model arrives.
        appScope.launch {
            models.changed.collect { runCatching { app.focusproject.notes.PendingTranscripts.run(this@FocusApp) } }
        }
        if (prefs.bubble) app.focusproject.bubble.BubbleService.start(this)
        if (prefs.lifeBall) app.focusproject.bubble.LifeBallService.start(this)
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
    }
}
