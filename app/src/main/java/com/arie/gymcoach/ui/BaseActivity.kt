package com.arie.gymcoach.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import com.arie.gymcoach.data.Images
import com.arie.gymcoach.ui.Ui.button
import com.arie.gymcoach.ui.Ui.dp
import com.arie.gymcoach.ui.Ui.lp
import com.arie.gymcoach.ui.Ui.row
import com.arie.gymcoach.ui.Ui.setupWindow
import com.arie.gymcoach.ui.Ui.text

/** Shared screen plumbing: window style, top bar with a clear "back home" button, voice input, photo picker. */
open class BaseActivity : Activity() {
    private val callbacks = HashMap<Int, (Int, Intent?) -> Unit>()
    private var nextReq = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindow()
    }

    fun topBar(title: String, color: Int = Ui.TEXT, backLabel: String = "→ בית"): View {
        val r = row()
        r.setPadding(dp(12), dp(10), dp(12), dp(6))
        r.addView(button(backLabel, Ui.CARD, 15f) { finish() }, lp(w = Ui.WRAP))
        r.addView(text(title, 24f, color, bold = true).apply { gravity = Gravity.START }, lp(w = 0, weight = 1f, side = dp(12)))
        return r
    }

    fun dialog(): AlertDialog.Builder = AlertDialog.Builder(this, android.R.style.Theme_Material_Light_Dialog_Alert)

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun launch(i: Intent, cb: (Int, Intent?) -> Unit): Boolean {
        val req = nextReq++
        callbacks[req] = cb
        return try {
            @Suppress("DEPRECATION") startActivityForResult(i, req); true
        } catch (e: ActivityNotFoundException) { callbacks.remove(req); false }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        callbacks.remove(requestCode)?.invoke(resultCode, data)
    }

    /** Speech to text in Hebrew. */
    fun startVoice(prompt: String, cb: (String) -> Unit) {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        }
        val ok = launch(i) { code, data ->
            if (code == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(cb)
        }
        if (!ok) toast("זיהוי דיבור לא זמין במכשיר. אפשר להקליד או להשתמש במיקרופון של המקלדת.")
    }

    /** Pick a photo from the gallery; it is copied into the app. Returns the stored path. */
    fun pickImage(cb: (String) -> Unit) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        val ok = launch(i) { code, data ->
            val uri = data?.data
            if (code == RESULT_OK && uri != null) {
                val path = Images.importImage(this, uri)
                if (path != null) cb(path) else toast("לא הצלחתי לטעון את התמונה")
            }
        }
        if (!ok) toast("אין אפליקציית גלריה זמינה")
    }

    fun createDocument(name: String, mime: String, cb: (Uri) -> Unit) {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime)
            .putExtra(Intent.EXTRA_TITLE, name)
        launch(i) { code, data -> if (code == RESULT_OK) data?.data?.let(cb) }
    }

    fun openDocument(cb: (Uri) -> Unit) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        launch(i) { code, data -> if (code == RESULT_OK) data?.data?.let(cb) }
    }

    fun LinearLayout.add(v: View, top: Int = 10) = addView(v, lp(top = dp(top)))
}
