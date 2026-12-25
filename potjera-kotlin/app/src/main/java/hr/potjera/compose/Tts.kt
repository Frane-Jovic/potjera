package hr.potjera.compose

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * Čitanje pitanja naglas ljudskim glasom — Android TextToSpeech (hrvatski hr-HR, rezervno default/en).
 * Radi i iz WebView JS mosta (pozivi dolaze s binder threada) — zato sve ide preko glavnog threada.
 */
class Tts(context: Context) {
    private val glavni = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile private var spreman = false
    @Volatile private var cekanje: String? = null

    init {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) { Log.d("Potjera", "TTS init: $status"); return@TextToSpeech }
                val t = tts ?: return@TextToSpeech
                var rez = TextToSpeech.LANG_NOT_SUPPORTED
                try {
                    rez = t.setLanguage(Locale("hr", "HR"))
                    if (rez == TextToSpeech.LANG_MISSING_DATA || rez == TextToSpeech.LANG_NOT_SUPPORTED) {
                        rez = t.setLanguage(Locale.getDefault())
                    }
                    if (rez == TextToSpeech.LANG_MISSING_DATA || rez == TextToSpeech.LANG_NOT_SUPPORTED) {
                        rez = t.setLanguage(Locale.ENGLISH)
                    }
                    t.setSpeechRate(0.97f)
                    try {
                        t.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                    } catch (_: Exception) { }
                } catch (e: Exception) { Log.d("Potjera", "TTS jezik: $e") }
                spreman = (rez != TextToSpeech.LANG_MISSING_DATA && rez != TextToSpeech.LANG_NOT_SUPPORTED)
                Log.d("Potjera", "TTS spreman: $spreman (rez=$rez)")
                val c = cekanje
                cekanje = null
                if (c != null) izgovori(c)
            }
        } catch (e: Exception) { Log.d("Potjera", "TTS: $e") }
    }

    fun izgovori(tekst: String?) {
        if (tekst == null || tekst.trim().isEmpty()) return
        glavni.post {
            val t = tts ?: return@post
            if (!spreman) { cekanje = tekst; return@post }
            try { t.speak(tekst, TextToSpeech.QUEUE_FLUSH, null, "potjera") }
            catch (e: Exception) { Log.d("Potjera", "TTS speak: $e") }
        }
    }

    fun zaustavi() {
        cekanje = null
        glavni.post { try { tts?.stop() } catch (_: Exception) { } }
    }

    fun shutdown() {
        cekanje = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
    }
}
