package com.arie.gymcoach.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Hebrew text-to-speech that briefly lowers ("ducks") the user's music instead of stopping it.
 * Audio focus is requested with AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK and released after speech ends.
 *
 * [sayAfterTap] stops whatever is being said right away and waits a moment, so a burst of taps
 * on the map produces only one phrase — about the last tap.
 */
class Speaker(ctx: Context, private val onStatus: (String?) -> Unit = {}) : TextToSpeech.OnInitListener {
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .setOnAudioFocusChangeListener { }
        .build()
    private val tts = TextToSpeech(ctx.applicationContext, this)
    private var ready = false
    private var pending: String? = null
    private val active = HashSet<String>()   // utterances that hold audio focus
    private var seq = 0
    private var debounced: Runnable? = null

    var rate: Float = 1.0f
        set(v) { field = v; if (ready) tts.setSpeechRate(v) }

    var muted: Boolean = false
        set(v) { field = v; if (v) stopNow() }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) { onStatus("מנוע הדיבור לא נטען"); return }
        val res = tts.setLanguage(Locale.forLanguageTag("he-IL"))
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            onStatus("אין קול עברי במנוע הדיבור. התקן 'עברית' בהגדרות > המרת טקסט לדיבור")
        } else onStatus(null)
        tts.setAudioAttributes(attrs)
        tts.setSpeechRate(rate)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = finished(id)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = finished(id)
            override fun onError(id: String?, code: Int) = finished(id)
            override fun onStop(id: String?, interrupted: Boolean) = finished(id)
        })
        ready = true
        pending?.let { pending = null; say(it) }
    }

    private fun finished(id: String?) {
        val empty = synchronized(active) { active.remove(id); active.isEmpty() }
        if (empty) releaseFocusSoon()
    }

    private fun releaseFocusSoon() {
        main.postDelayed({ if (synchronized(active) { active.isEmpty() }) audio.abandonAudioFocusRequest(focus) }, 400)
    }

    /** Automatic cue: queued after anything already being said. */
    fun say(text: String, flush: Boolean = false) {
        if (muted) return
        if (!ready) { pending = text; return }
        audio.requestAudioFocus(focus)
        val id = "u${seq++}"
        synchronized(active) { if (flush) active.clear(); active += id }
        tts.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), id)
    }

    /** Answer to a tap: cut the current sentence now, speak only if no other tap follows within [delayMs]. */
    fun sayAfterTap(text: String, delayMs: Long = 650) {
        stopNow()
        if (muted) return
        val r = Runnable { debounced = null; say(text, flush = true) }
        debounced = r
        main.postDelayed(r, delayMs)
    }

    fun stopNow() {
        debounced?.let { main.removeCallbacks(it) }
        debounced = null
        if (ready) tts.stop()
        synchronized(active) { active.clear() }
        releaseFocusSoon()
    }

    fun shutdown() {
        stopNow()
        tts.shutdown()
        audio.abandonAudioFocusRequest(focus)
    }
}
