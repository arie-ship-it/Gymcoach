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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Hebrew text-to-speech that briefly lowers ("ducks") the user's music instead of stopping it.
 * Audio focus is requested with AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK and released after the last
 * queued phrase finishes, so the music comes back to full volume.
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
    private val pending = ArrayList<String>()
    private val inFlight = AtomicInteger(0)
    private var seq = 0
    var rate: Float = 1.0f
        set(v) { field = v; if (ready) tts.setSpeechRate(v) }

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
            override fun onDone(id: String?) = finished()
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = finished()
            override fun onError(id: String?, code: Int) = finished()
        })
        ready = true
        val queued = ArrayList(pending); pending.clear()
        queued.forEach { say(it) }
    }

    private fun finished() {
        if (inFlight.decrementAndGet() <= 0) {
            inFlight.set(0)
            // Small delay so back-to-back phrases don't make the music pump up and down.
            main.postDelayed({ if (inFlight.get() == 0) audio.abandonAudioFocusRequest(focus) }, 400)
        }
    }

    fun say(text: String) {
        if (!ready) { pending += text; return }
        audio.requestAudioFocus(focus)
        inFlight.incrementAndGet()
        tts.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), "u${seq++}")
    }

    fun shutdown() {
        tts.stop(); tts.shutdown()
        audio.abandonAudioFocusRequest(focus)
    }
}
