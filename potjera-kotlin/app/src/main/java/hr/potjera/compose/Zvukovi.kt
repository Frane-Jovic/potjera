package hr.potjera.compose

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.sin

/** Zvukovi (sintetizirani u kodu, bez zvučnih datoteka) i vizualni efekti za solo igru i dvoboj. */
object Zvukovi {
    /** Jedan ton: frekvencija (Hz), početak i trajanje (s), glasnoća 0..1. */
    private class Ton(val hz: Double, val od: Double, val traje: Double, val jacina: Double)

    enum class Vrsta { ULAZ, START, ODABIR, TOCNO, NETOCNO, TIK, KORAK, LOVAC, PONUDA, ALARM, UHVACEN, PROSAO, POBJEDA }

    private const val FS = 22050
    var ukljucen = true

    /** Zadnji vizualni efekt: redni broj (da se isti efekt može ponoviti) i vrsta. */
    var efekt by mutableStateOf(0 to Vrsta.TIK)
        private set
    private var redni = 0
    private val glavni = Handler(Looper.getMainLooper())

    private fun tonovi(v: Vrsta): List<Ton> = when (v) {
        Vrsta.ULAZ -> listOf(Ton(520.0, 0.0, .08, .5), Ton(780.0, .08, .12, .5))
        Vrsta.START -> listOf(Ton(262.0, 0.0, .18, .45), Ton(330.0, .12, .18, .45), Ton(392.0, .24, .18, .45), Ton(523.0, .36, .5, .5))
        Vrsta.ODABIR -> listOf(Ton(180.0, 0.0, .09, .5), Ton(360.0, .05, .1, .4))
        Vrsta.TOCNO -> listOf(Ton(660.0, 0.0, .12, .6), Ton(880.0, .1, .12, .6), Ton(1320.0, .2, .3, .5))
        Vrsta.NETOCNO -> listOf(Ton(220.0, 0.0, .16, .7), Ton(147.0, .15, .36, .7))
        Vrsta.TIK -> listOf(Ton(1400.0, 0.0, .045, .25))
        Vrsta.KORAK -> listOf(Ton(440.0, 0.0, .08, .5), Ton(880.0, .07, .12, .5))
        Vrsta.LOVAC -> listOf(Ton(110.0, 0.0, .28, 1.0), Ton(65.0, .05, .35, .9))
        Vrsta.PONUDA -> listOf(Ton(392.0, 0.0, .14, .4), Ton(523.0, .12, .14, .4), Ton(784.0, .24, .36, .45))
        Vrsta.ALARM -> listOf(Ton(880.0, 0.0, .12, .35), Ton(660.0, .14, .12, .35), Ton(880.0, .28, .12, .35), Ton(660.0, .42, .12, .35))
        Vrsta.UHVACEN -> listOf(Ton(392.0, 0.0, .22, .5), Ton(311.0, .2, .22, .5), Ton(233.0, .4, .22, .5), Ton(110.0, .6, .8, .8))
        Vrsta.PROSAO -> listOf(Ton(523.0, 0.0, .13, .55), Ton(659.0, .12, .13, .55), Ton(784.0, .24, .13, .55), Ton(1047.0, .36, .55, .6))
        Vrsta.POBJEDA -> listOf(Ton(523.0, 0.0, .14, .45), Ton(523.0, .16, .14, .45), Ton(523.0, .32, .14, .45),
            Ton(698.0, .48, .4, .5), Ton(659.0, .9, .16, .45), Ton(784.0, 1.08, .8, .4), Ton(1047.0, 1.08, .8, .35))
    }

    private fun uzorci(tonovi: List<Ton>): ShortArray {
        val kraj = tonovi.maxOf { it.od + it.traje }
        val zbroj = DoubleArray((kraj * FS).toInt() + 1)
        for (t in tonovi) {
            val start = (t.od * FS).toInt()
            val n = (t.traje * FS).toInt()
            for (i in 0 until n) {
                if (start + i >= zbroj.size) break
                val x = i.toDouble() / FS
                // kratki napad, pa eksponencijalno gašenje; drugi harmonik daje puniji ton
                val ovojnica = minOf(1.0, x / 0.012) * Math.exp(-4.0 * x / t.traje)
                zbroj[start + i] += t.jacina * ovojnica * (sin(2 * PI * t.hz * x) + 0.3 * sin(4 * PI * t.hz * x))
            }
        }
        return ShortArray(zbroj.size) { (zbroj[it].coerceIn(-1.3, 1.3) / 1.3 * 26000).toInt().toShort() }
    }

    @Suppress("DEPRECATION")
    private fun pusti(v: Vrsta) {
        Thread {
            try {
                val pod = uzorci(tonovi(v))
                val traka = AudioTrack(
                    AudioManager.STREAM_MUSIC, FS, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, pod.size * 2, AudioTrack.MODE_STATIC
                )
                traka.write(pod, 0, pod.size)
                traka.play()
                glavni.postDelayed({ try { traka.release() } catch (_: Exception) { } }, pod.size * 1000L / FS + 200)
            } catch (_: Exception) { }
        }.start()
    }

    fun sviraj(v: Vrsta, odgodaMs: Long = 0) {
        glavni.postDelayed({
            if (v != Vrsta.TIK) efekt = (++redni) to v
            if (ukljucen) pusti(v)
        }, odgodaMs)
    }
}

/** Sloj preko cijelog ekrana: bljesak (točno / netočno / Lovac) i konfeti (prolaz / pobjeda). Ne hvata dodire. */
@Composable
fun EfektiSloj() {
    val (redni, vrsta) = Zvukovi.efekt
    val napredak = remember { Animatable(1f) }
    // ne ponavljaj efekt koji je već bio prije nego što je sloj nastao
    val pocetni = remember { redni }
    val slavlje = vrsta == Zvukovi.Vrsta.PROSAO || vrsta == Zvukovi.Vrsta.POBJEDA
    LaunchedEffect(redni) {
        if (redni == pocetni) return@LaunchedEffect
        napredak.snapTo(0f)
        napredak.animateTo(1f, tween(durationMillis = if (slavlje) 2800 else 600, easing = LinearEasing))
    }
    val boja = when (vrsta) {
        Zvukovi.Vrsta.TOCNO -> Color(0xFF14A85C)
        Zvukovi.Vrsta.NETOCNO, Zvukovi.Vrsta.LOVAC, Zvukovi.Vrsta.UHVACEN, Zvukovi.Vrsta.ALARM -> Color(0xFFE3212F)
        else -> null
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = napredak.value
        if (t >= 1f) return@Canvas
        if (boja != null) drawRect(color = boja, alpha = 0.3f * (1f - t))
        if (slavlje) {
            val boje = listOf(Color(0xFFFFC83D), Color(0xFF1F6BFF), Color(0xFFE3212F), Color(0xFF14A85C), Color.White)
            val s = size.minDimension / 60f
            for (i in 0 until 140) {
                val x = ((i * 0.618034f) % 1f) * size.width + sin(t * 9f + i) * s * 2
                val y = -((i * 0.414214f) % 1f) * size.height + t * size.height * (1.6f + (i % 7) * 0.12f)
                drawRect(color = boje[i % boje.size], topLeft = Offset(x, y), size = Size(s, s * 0.5f))
            }
        }
    }
}
