package com.arie.gymcoach.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.arie.gymcoach.R
import com.arie.gymcoach.core.Engine
import com.arie.gymcoach.core.Phase
import com.arie.gymcoach.core.Speech
import com.arie.gymcoach.core.StepKind
import com.arie.gymcoach.data.HistoryStore
import com.arie.gymcoach.data.PlanStore
import com.arie.gymcoach.data.Prefs
import com.arie.gymcoach.data.Session
import com.arie.gymcoach.ui.WorkoutActivity

/**
 * Foreground service that runs the workout: keeps the timer going with the screen off,
 * speaks, and shows a persistent notification with control buttons (usable from the lock screen).
 */
class WorkoutService : Service() {

    companion object {
        const val ACTION_START = "start"
        const val ACTION_RESTART_REST = "restart_rest"
        const val ACTION_PAUSE = "pause"
        const val ACTION_NEXT = "next"
        const val ACTION_PREV = "prev"
        const val ACTION_STOP = "stop"
        private const val CHANNEL = "workout"
        private const val NOTIF_ID = 1

        /** The running workout, read by the UI. Null when idle. */
        @Volatile var engine: Engine? = null; private set
        @Volatile var ttsProblem: String? = null; private set

        fun send(ctx: Context, action: String) {
            val i = Intent(ctx, WorkoutService::class.java).setAction(action)
            if (action == ACTION_START) ctx.startForegroundService(i) else ctx.startService(i)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var speaker: Speaker
    private lateinit var history: HistoryStore
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotifText = ""
    private var lastSavedSignature = ""
    private var stopping = false

    private val ticker = object : Runnable {
        override fun run() {
            val e = engine ?: return
            e.tick()
            afterChange()
            if (e.phase != Phase.DONE) handler.postDelayed(this, 250)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        history = HistoryStore(this)
        speaker = Speaker(this) { ttsProblem = it }
        speaker.rate = Prefs(this).speechRate
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "אימון פעיל", NotificationManager.IMPORTANCE_LOW).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startWorkout()
            ACTION_RESTART_REST -> engine?.restartRest()
            ACTION_PAUSE -> engine?.togglePause()
            ACTION_NEXT -> engine?.next()
            ACTION_PREV -> engine?.prev()
            ACTION_STOP -> {
                engine?.let { if (it.phase != Phase.DONE) { it.stop(); speaker.say("האימון נעצר") } }
            }
        }
        if (engine == null) { stopSelf(); return START_NOT_STICKY }
        afterChange()
        return START_NOT_STICKY
    }

    private fun startWorkout() {
        if (engine?.let { it.phase != Phase.DONE } == true) return // already running
        stopping = false
        startForegroundCompat(buildNotification("מתחילים…"))
        val wl = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GymCoach:workout")
        wl.acquire(4 * 60 * 60 * 1000L)
        wakeLock = wl
        val e = Engine(
            plan = PlanStore(this).load(),
            clock = { SystemClock.elapsedRealtime() },
            wall = { System.currentTimeMillis() },
            speak = { speaker.say(it) },
            warnBeforeEnd = Prefs(this).warnBeforeEnd,
        )
        engine = e
        lastSavedSignature = ""
        e.start()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(NOTIF_ID, n)
    }

    /** Persist when something meaningful changed, refresh the notification, and wind down when done. */
    private fun afterChange() {
        val e = engine ?: return
        val sig = "${e.index}/${e.phase}/${e.records.size}/${e.records.sumOf { it.restResets }}"
        if (sig != lastSavedSignature) {
            lastSavedSignature = sig
            saveHistory(e)
        }
        updateNotification(e)
        if (e.phase == Phase.DONE && !stopping) {
            stopping = true
            handler.removeCallbacks(ticker)
            // Leave time for the final phrase to be spoken, then shut down.
            handler.postDelayed({
                if (engine?.phase == Phase.DONE) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }, 8000)
        }
    }

    private fun saveHistory(e: Engine) {
        if (e.records.isEmpty()) return
        runCatching {
            history.save(Session(e.startedAtWall, System.currentTimeMillis(),
                e.phase == Phase.DONE && e.index >= e.steps.lastIndex, e.records.toList()))
        }
    }

    private fun statusText(e: Engine): Pair<String, String> {
        if (e.phase == Phase.DONE) return "האימון הסתיים" to ""
        val s = e.step ?: return "" to ""
        val ex = e.exercise!!
        val title = when (s.kind) {
            StepKind.WARMUP -> "${ex.group} · חימום"
            StepKind.WORK -> "${ex.group} · סט ${s.setNo}/${s.totalSets} · ${s.reps} חזרות · ${Speech.weightDisplay(s.weight, ex.weightMode)}"
            StepKind.SPRINT -> "אירובי · מחזור ${s.setNo}/${s.totalSets}"
        }
        val phase = when {
            e.paused -> "מושהה"
            s.kind == StepKind.SPRINT && e.phase == Phase.WORK -> "ספרינט"
            s.kind == StepKind.SPRINT -> "הליכה"
            e.phase == Phase.WORK -> "בסט"
            else -> "מנוחה"
        }
        return title to "$phase · ${Speech.clock(e.remainingSec())}"
    }

    private fun updateNotification(e: Engine) {
        val (t, b) = statusText(e)
        val key = "$t|$b|${e.paused}"
        if (key == lastNotifText) return
        lastNotifText = key
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(t, b, e.paused))
    }

    private fun action(icon: Int, title: String, act: String, req: Int): Notification.Action {
        val pi = PendingIntent.getService(this, req,
            Intent(this, WorkoutService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(Icon.createWithResource(this, icon), title, pi).build()
    }

    private fun buildNotification(title: String, body: String = "", paused: Boolean = false): Notification {
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, WorkoutActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_WORKOUT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action(R.drawable.ic_restart, "מנוחה מחדש", ACTION_RESTART_REST, 1))
            .addAction(action(R.drawable.ic_pause, if (paused) "המשך" else "השהה", ACTION_PAUSE, 2))
            .addAction(action(R.drawable.ic_next, "הבא", ACTION_NEXT, 3))
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        engine?.let { if (it.phase != Phase.DONE) { it.stop(); saveHistory(it) } }
        engine = null
        wakeLock?.let { if (it.isHeld) it.release() }
        speaker.shutdown()
        super.onDestroy()
    }
}
