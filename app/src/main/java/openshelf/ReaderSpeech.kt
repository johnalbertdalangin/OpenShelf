package openshelf

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import java.io.File
import java.util.UUID
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

internal fun pdfText(context: Context, file: File, page: Int): String {
    PDFBoxResourceLoader.init(context.applicationContext)
    return PDDocument.load(file).use {
        val stripper = PDFTextStripper()
        stripper.startPage = page + 1
        stripper.endPage = page + 1
        stripper.getText(it)
    }
}

internal class ReaderSpeech(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var finished: ((Boolean) -> Unit)? = null
    private var prefix = ""
    private var last = ""
    var speaking by mutableStateOf(false)
    var feedback by mutableStateOf("")
    private val engine = TextToSpeech(context.applicationContext) {
        ready = it == TextToSpeech.SUCCESS
        failed = !ready
        if (!ready) feedback = "Install or enable an Android speech engine to listen."
    }
    init {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) { main.post { if (id == last) { speaking = false; finished?.invoke(true); finished = null } } }
            @Deprecated("Android callback")
            override fun onError(id: String) { main.post { if (prefix.isEmpty() || !id.startsWith(prefix)) return@post; speaking = false; finished?.invoke(false); finished = null; feedback = "Speech failed. Check the installed voice data." } }
        })
    }
    fun read(text: String, rate: Float, done: (Boolean) -> Unit) {
        stop()
        if (text.isBlank()) { feedback = "This page has no readable text."; done(false); return }
        if (!ready) { feedback = "Speech engine is unavailable or still starting."; done(false); return }
        feedback = ""
        engine.setSpeechRate(rate.coerceIn(0.75f, 1.25f))
        val chunks = text.chunked(minOf(3000,TextToSpeech.getMaxSpeechInputLength()))
        val session = UUID.randomUUID().toString()
        finished = done
        prefix = "$session-"
        last = "$session-${chunks.lastIndex}"
        speaking = true
        for ((i,chunk) in chunks.withIndex()) {
            if (engine.speak(chunk, TextToSpeech.QUEUE_ADD, null, "$session-$i") == TextToSpeech.ERROR) {
                stop(); done(false); feedback = "Speech unavailable. Check the language and offline voice in Android settings."
                break
            }
        }
    }
    fun stop() { finished = null; prefix = ""; last = ""; speaking = false; engine.stop() }
    fun close() { stop(); engine.shutdown() }
}
