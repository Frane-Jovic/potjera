package hr.potjera.compose

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * Čitanje pitanja naglas ljudskim glasom — Android TextToSpeech (hrvatski hr-HR, rezervno default/en).
 * Radi i iz WebView JS mosta (pozivi dolaze s binder threada) — zato sve ide preko glavnog threada.
 *
 * Prirodnije čitanje:
 *  - tekst se prije govora pročisti u [TtsPretprocesor] (akronimi, rimski brojevi, simboli, zagrade…)
 *  - [izgovoriPitanje] čita pitanje, pa opcije "Odgovor A. …" s kratkim pauzama (playSilentUtterance)
 *  - [brzina] govora: brže u brzopoteznim rundama, normalno na ploči
 *  - kratki "ding" prije pitanja (mozak se prebaci na slušanje)
 *  - [zaustavi] odmah prekida govor (na odgovor, istek vremena, mute)
 */
class Tts(context: Context) {
    companion object {
        const val BRZINA_NORMALNA = 0.97f
        const val BRZINA_BRZA = 1.14f
        const val PAUZA_OPCIJA_MS = 220L
        const val DING_MS = 150L
    }

    private val glavni = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile private var spreman = false
    @Volatile private var generacija = 0
    private var cekanje: (() -> Unit)? = null
    private var ton: ToneGenerator? = null
    private var brojac = 0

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
                    t.setSpeechRate(BRZINA_NORMALNA)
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
                c?.invoke()
            }
        } catch (e: Exception) { Log.d("Potjera", "TTS: $e") }
    }

    /** Opći govor (najave, poruke) — tekst se automatski očisti za TTS. */
    fun izgovori(tekst: String?) {
        if (tekst.isNullOrBlank()) return
        val ociscen = TtsPretprocesor.ocisti(tekst)
        if (ociscen.isEmpty()) return
        val g = ++generacija
        glavni.post {
            val t = tts ?: return@post
            if (!spreman) { cekanje = { izgovori(tekst) }; return@post }
            if (g != generacija) return@post
            try {
                t.stop()
                t.setSpeechRate(BRZINA_NORMALNA)
                t.speak(ociscen, TextToSpeech.QUEUE_FLUSH, null, "potjera-" + (++brojac))
            } catch (e: Exception) { Log.d("Potjera", "TTS speak: $e") }
        }
    }

    /**
     * Čita pitanje, pa (ako [opcije] nije null) opcije "Odgovor A. …", "Odgovor B. …", "Odgovor C. …"
     * s kratkim pauzama između. [brzina] npr. [BRZINA_BRZA] za brzopoteznu rundu.
     */
    fun izgovoriPitanje(
        pitanje: String?,
        opcije: List<String>?,
        brzina: Float = BRZINA_NORMALNA,
        ding: Boolean = true
    ) {
        if (pitanje.isNullOrBlank()) return
        val q = TtsPretprocesor.pitanje(pitanje)
        val o = ArrayList<String>()
        if (opcije != null) {
            for (i in 0 until minOf(opcije.size, 3)) o.add(TtsPretprocesor.opcija(SoloIgra.L[i], opcije[i]))
        }
        val g = ++generacija
        glavni.post {
            val t = tts ?: return@post
            if (!spreman) { cekanje = { izgovoriPitanje(pitanje, opcije, brzina, ding) }; return@post }
            if (g != generacija) return@post
            try {
                t.stop()
                t.setSpeechRate(brzina)
                val id = "potjera-" + (++brojac)
                if (ding) {
                    zvukDing()
                    glavni.postDelayed({ if (g == generacija) govoriPitanjeSada(t, q, o, id) }, DING_MS)
                } else {
                    govoriPitanjeSada(t, q, o, id)
                }
            } catch (e: Exception) { Log.d("Potjera", "TTS pitanje: $e") }
        }
    }

    private fun govoriPitanjeSada(t: TextToSpeech, q: String, opcije: List<String>, id: String) {
        try {
            t.speak(q, TextToSpeech.QUEUE_FLUSH, null, id)
            for ((i, o) in opcije.withIndex()) {
                t.playSilentUtterance(PAUZA_OPCIJA_MS, TextToSpeech.QUEUE_ADD, "$id-p$i")
                t.speak(o, TextToSpeech.QUEUE_ADD, null, "$id-o$i")
            }
        } catch (e: Exception) { Log.d("Potjera", "TTS pitanje speak: $e") }
    }

    /** Kratki "ding" prije čitanja pitanja. */
    private fun zvukDing() {
        try {
            val g = ton ?: ToneGenerator(AudioManager.STREAM_MUSIC, 45).also { ton = it }
            g.startTone(ToneGenerator.TONE_PROP_ACK, DING_MS.toInt())
        } catch (e: Exception) { Log.d("Potjera", "TTS ding: $e") }
    }

    /** Odmah prekida govor (i poništava zakašnjeli početak pitanja). */
    fun zaustavi() {
        generacija++
        cekanje = null
        glavni.post {
            try { tts?.stop() } catch (_: Exception) { }
            try { ton?.stopTone() } catch (_: Exception) { }
        }
    }

    fun shutdown() {
        generacija++
        cekanje = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        try { ton?.release() } catch (_: Exception) { }
        ton = null
        tts = null
    }
}
