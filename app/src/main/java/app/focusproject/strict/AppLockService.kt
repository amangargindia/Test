package app.focusproject.strict

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import app.focusproject.R

/**
 * Enforces the app lock. It looks at every app window on screen whenever windows change, and once
 * a second while a lock runs:
 *  - a blocked app filling the screen is covered at once and sent to the home screen;
 *  - a blocked app in split screen, a floating window or picture in picture is covered where it is, and its sound
 *    is paused (Focus takes the audio focus);
 *  - Settings, installers and the phone manager are blocked like any other app, so the lock cannot be switched off,
 *    Focus cannot be force-stopped or uninstalled, until the lock ends.
 * The covers are accessibility overlays: they sit above every app window, floating ones included, and need no
 * extra permission.
 */
class AppLockService : AccessibilityService() {
    private val lock by lazy { StrictLock.of(this) }
    private val blocks by lazy { AppBlocks.of(this) }
    /** Set by the last check: what the cover says when no focus lock runs (an app block or a guarded Settings page). */
    private var blockText: String? = null
    private val main = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val covers = mutableListOf<Pair<LockPolicy.Win, View>>()
    private var lastEventPkg: String? = null
    private var holdingAudio = false
    private var homeAt = 0L
    private val focusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { }.build()
    }

    private var wasLocked = false
    private var wasBlocking = false
    private val tick = object : Runnable {
        override fun run() {
            lock.checkpoint()
            blocks.checkpoint()
            evaluate()
            val locked = lock.appsLocked
            val blocking = blocks.active
            // The lock or the last block just ended: lift the owner restrictions now, not only when the alarm fires.
            if ((wasLocked && !locked) || (wasBlocking && !blocking)) runCatching { LockControl.sync(this@AppLockService) }
            wasLocked = locked; wasBlocking = blocking
            if (locked) main.postDelayed(this, 1000) else if (blocking) main.postDelayed(this, 3000)
        }
    }
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> main.post { restartTick() } }

    override fun onServiceConnected() {
        super.onServiceConnected()
        alive = true
        lock.listen(changed)
        blocks.listen(changed)
        runCatching { LockControl.sync(this) }
        restartTick()
    }

    private fun restartTick() { main.removeCallbacks(tick); main.post(tick) }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) event.packageName?.toString()?.let { lastEventPkg = it }
        // Also when covers are still up: the lock may just have ended.
        if (lock.appsLocked || covers.isNotEmpty() || blocks.active) evaluate()
    }

    private var known: Pair<Set<String>, Set<String>>? = null
    private var knownAt = 0L
    /** Launchers and keyboards that stay usable; read at most every 5 s. */
    private fun homeAndKeyboards(): Pair<Set<String>, Set<String>> {
        val now = SystemClock.elapsedRealtime()
        known?.takeIf { now - knownAt < 5000 }?.let { return it }
        // Snapshot from the start of the lock (launcher and keyboards then); a lock from before it existed reads them now.
        val trusted = lock.homeAtStart.ifEmpty { LockControl.defaultHome(this) + LockControl.keyboards(this) }
        return (trusted to emptySet<String>()).also { known = it; knownAt = now }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        alive = false
        lock.unlisten(changed)
        blocks.unlisten(changed)
        main.removeCallbacksAndMessages(null)
        removeCovers(); releaseAudio()
        super.onDestroy()
    }

    /** Never lets an error through: a crashing accessibility service is switched off by Android. */
    private fun evaluate() {
        try { evaluateNow() } catch (t: Throwable) { android.util.Log.w("AppLock", "evaluate", t) }
    }

    private fun evaluateNow() {
        val locked = lock.appsLocked
        val blocked = blocks.blocked()
        if (!locked && blocked.isEmpty()) { removeCovers(); releaseAudio(); blockText = null; return }
        val chosen = lock.allowed
        val (home, keyboards) = homeAndKeyboards()
        val allowed = { pkg: String -> pkg !in blocked && (!locked || LockPolicy.allowed(pkg, packageName, home, keyboards, chosen)) }
        val screen = screenSize()
        val wins = appWindows()
        var plan = LockPolicy.plan(wins, screen.x, screen.y, allowed)
        if (!locked) {
            val hit = wins.firstOrNull { it.pkg != null && it.pkg in blocked }?.pkg
            blockText = hit?.let { p ->
                val until = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(blocks.endsAt(p)))
                "${label(p)} is blocked until $until."
            }
            // While a block runs, the Settings pages that switch Focus's protection off are closed.
            if (!plan.blocked && guardedSettingsOnScreen()) {
                blockText = "Focus's protection cannot be switched off while an app block is running."
                plan = LockPolicy.Plan(true, listOf(LockPolicy.Win(null, 0, 0, screen.x, screen.y)))
            }
        }
        if (plan.goHome) {
            showCovers(plan.cover, full = true)
            val now = System.currentTimeMillis()
            if (now - homeAt > 700) { homeAt = now; performGlobalAction(GLOBAL_ACTION_HOME) }
        } else showCovers(plan.cover, full = false)
        if (plan.blocked) holdAudio() else releaseAudio()
    }

    private fun appWindows(): List<LockPolicy.Win> {
        val list: List<AccessibilityWindowInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= 30) windowsOnAllDisplays.let { m -> (0 until m.size()).flatMap { m.valueAt(it) } } else windows
        }.getOrDefault(emptyList())
        val r = Rect()
        return list.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION || it.type == AccessibilityWindowInfo.TYPE_SYSTEM }.mapNotNull { w ->
            w.getBoundsInScreen(r)
            val overlay = w.type == AccessibilityWindowInfo.TYPE_SYSTEM
            // A window whose content cannot be read is the active app's when it is the active one.
            val pkg = runCatching { w.root?.packageName?.toString() }.getOrNull() ?: if (!overlay && w.isActive) lastEventPkg else null
            // Overlays of the phone itself (status bar, navigation, screenshots) are left alone; other apps' are not.
            if (overlay && (pkg == null || isSystemApp(pkg))) return@mapNotNull null
            LockPolicy.Win(pkg, r.left, r.top, r.right, r.bottom, overlay)
        }
    }

    private val systemApps = HashMap<String, Boolean>()
    private fun isSystemApp(pkg: String): Boolean = systemApps.getOrPut(pkg) {
        runCatching { packageManager.getApplicationInfo(pkg, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
    }

    private fun screenSize(): android.graphics.Point {
        val p = android.graphics.Point()
        if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { p.x = it.width(); p.y = it.height() }
        else @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(p)
        return p
    }

    // ---- covers ----

    private fun showCovers(want: List<LockPolicy.Win>, full: Boolean) {
        val same = want.size == covers.size && want.zip(covers).all { (a, b) -> a.left == b.first.left && a.top == b.first.top && a.right == b.first.right && a.bottom == b.first.bottom }
        if (same) { covers.forEach { updateText(it.second) }; return }
        removeCovers()
        for (w in want) {
            val v = coverView(full || want.size == 1 && w.area > 0 && w.right - w.left > 400)
            val lp = WindowManager.LayoutParams(
                w.right - w.left, w.bottom - w.top, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE,
            ).apply { gravity = Gravity.TOP or Gravity.START; x = w.left; y = w.top }
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (runCatching { wm.addView(v, lp) }.isSuccess) covers += w to v
        }
    }

    private fun coverView(withButtons: Boolean): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Color.rgb(18, 18, 20))
        setPadding(48, 48, 48, 48)
        isClickable = true   // touches stop here
        addView(TextView(context).apply {
            text = if (lock.appsLocked) "Locked for focus" else "Blocked"; setTextColor(Color.WHITE); textSize = 22f; gravity = Gravity.CENTER
        })
        addView(TextView(context).apply {
            tag = "left"; setTextColor(Color.rgb(190, 190, 200)); textSize = 15f; gravity = Gravity.CENTER; setPadding(0, 16, 0, 24)
        })
        if (withButtons) {
            addView(Button(context).apply {
                text = "Back to Focus"
                setOnClickListener {
                    packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            })
            addView(Button(context).apply { text = "Home screen"; setOnClickListener { performGlobalAction(GLOBAL_ACTION_HOME) } })
        }
        updateText(this)
    }

    private fun updateText(v: View) {
        if (!lock.appsLocked) { blockText?.let { (v.findViewWithTag<TextView>("left"))?.text = it }; return }
        val left = lock.remainingMs()
        val min = (left + 59_999) / 60_000
        val until = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(lock.endsAt))
        (v.findViewWithTag<TextView>("left"))?.text = "Only allowed apps open until $until ($min min left)."
    }

    private val markers by lazy {
        listOf(getString(R.string.app_lock_description), getString(R.string.app_lock_summary), getString(R.string.lock_admin_description)).map { it.take(48) }
    }

    /** A Settings window showing one of Focus's own descriptions: the page that switches the app lock or the admin off. */
    private fun guardedSettingsOnScreen(): Boolean = runCatching {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString()
        AppBlockPolicy.guardedScreen(pkg, texts(root), markers)
    }.getOrDefault(false)

    private fun texts(root: android.view.accessibility.AccessibilityNodeInfo): Sequence<String> = sequence {
        val stack = ArrayDeque(listOf(root)); var n = 0
        while (stack.isNotEmpty() && n < 600) {
            val node = stack.removeLast(); n++
            node.text?.let { yield(it.toString()) }
            node.contentDescription?.let { yield(it.toString()) }
            for (i in 0 until node.childCount) node.getChild(i)?.let { stack.addLast(it) }
        }
    }

    private fun label(pkg: String) = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    private fun removeCovers() {
        covers.forEach { runCatching { wm.removeView(it.second) } }
        covers.clear()
    }

    private fun holdAudio() {
        if (holdingAudio) return
        holdingAudio = audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun releaseAudio() {
        if (!holdingAudio) return
        audio.abandonAudioFocusRequest(focusRequest); holdingAudio = false
    }

    companion object {
        /** True while the system has the service running (the setup screen also checks the settings). */
        @Volatile var alive = false; private set
    }
}
