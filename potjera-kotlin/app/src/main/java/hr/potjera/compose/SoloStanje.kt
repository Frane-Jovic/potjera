package hr.potjera.compose

import android.content.res.AssetManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Random

/** Stil prikaza opcije odgovora. */
object StilOpcije {
    const val NORMALNO = 0
    const val ODABRANO = 1
    const val TOCNO = 2
    const val NETOCNO = 3
    const val LOVAC = 4
    const val PRIGUSENO = 5
}

data class OpcijaStanje(val tekst: String = "", val stil: Int = StilOpcije.NORMALNO, val omogucena: Boolean = false)

data class PonudaStanje(
    val vidljiva: Boolean = false,
    val gumbi: List<String> = emptyList(),
    val omoguceni: List<Boolean> = emptyList(),
    val odabran: Int = -1,
    val pod: String = ""
)

/**
 * State holder za solo igru u Jetpack Compose: implementira [SoloIgra.Sat] i [SoloIgra.Pozornica],
 * a sve što UI treba drži u Compose stateovima (mutableStateOf).
 */
class SoloStanje(private val assets: AssetManager, private val tts: Tts) : SoloIgra.Sat, SoloIgra.Pozornica {
    private val glavni = Handler(Looper.getMainLooper())
    private val rnd = Random()
    private var bazen: Pitanja.Bazen? = null
    var igra: SoloIgra? = null
        private set

    // ---- početni ekran / učitavanje ----
    var ucitava by mutableStateOf(false)
    var ucitano by mutableStateOf(false)
    var greska by mutableStateOf<String?>(null)
    var tezina by mutableStateOf(1)
    var brzi by mutableStateOf(false)
    var citaj by mutableStateOf(true)
    var citajOpcije by mutableStateOf(true)

    // ---- ekran: 0 = početak, 1 = igra, 2 = kraj ----
    var strana by mutableStateOf(0)

    // ---- igra ----
    var faza by mutableStateOf(SoloIgra.POCETAK)
    var pit by mutableStateOf<Pit?>(null)
    var pod by mutableStateOf("")
    var pojedTocnih by mutableStateOf(0)
    var status by mutableStateOf("")
    var statusDobro by mutableStateOf(true)
    var timerKraj by mutableStateOf(0L)
    var timerSakrij by mutableStateOf(false)
    var plocaIg by mutableStateOf(0)
    var plocaLov by mutableStateOf(0)
    var plocaVidljiva by mutableStateOf(false)
    var plocaPoljaVidljiva by mutableStateOf(false)
    var lovTrakaVidljiva by mutableStateOf(false)
    var lovPoz by mutableStateOf(0)
    var koraci by mutableStateOf(0)
    var opcije by mutableStateOf(listOf(OpcijaStanje(), OpcijaStanje(), OpcijaStanje()))
    var opcijeVidljive by mutableStateOf(false)
    var preskociVidljiv by mutableStateOf(false)
    var ponuda by mutableStateOf(PonudaStanje())
    var ulog by mutableStateOf(0)
    var prednost by mutableStateOf(0)

    // ---- kraj ----
    var krajPobjeda by mutableStateOf(false)
    var krajPod by mutableStateOf("")
    var krajIznos by mutableStateOf("")
    var krajStat by mutableStateOf("")

    // ============================================================
    //  Učitavanje pitanja i upravljanje igrom
    // ============================================================
    fun ucitaj() {
        if (ucitano || ucitava) return
        ucitava = true
        greska = null
        Thread({
            try {
                val json = assets.open("kviz_podaci.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val sva = Pitanja.ucitaj(json)
                glavni.post {
                    if (sva.size < 10) {
                        greska = "Baza pitanja je prazna ili oštećena."
                        ucitava = false
                        return@post
                    }
                    val b = Pitanja.Bazen(sva, rnd)
                    bazen = b
                    val ig = SoloIgra(b, this, this, rnd)
                    ig.postaviTezinu(tezina)
                    ig.postaviTempo(brzi)
                    igra = ig
                    ucitano = true
                    ucitava = false
                }
            } catch (e: Exception) {
                glavni.post {
                    greska = e.message ?: "Greška pri učitavanju pitanja"
                    ucitava = false
                }
            }
        }, "potjera-pitanja").start()
    }

    fun odaberiTezinu(i: Int) {
        tezina = i
        igra?.postaviTezinu(i)
    }

    fun odaberiTempo(brziTempo: Boolean) {
        brzi = brziTempo
        igra?.postaviTempo(brziTempo)
    }

    fun igraj() {
        val ig = igra ?: return
        if (!ucitano) return
        if (ig.faza != SoloIgra.POCETAK && ig.faza != SoloIgra.KRAJ) return
        ig.postaviTezinu(tezina)
        ig.postaviTempo(brzi)
        ponuda = PonudaStanje()
        pojedTocnih = 0
        ulog = 0
        prednost = 0
        opcijeVidljive = false
        preskociVidljiv = false
        plocaVidljiva = false
        lovTrakaVidljiva = false
        Zvukovi.sviraj(Zvukovi.Vrsta.START)
        ig.pokreni()
    }

    fun promijeniPostavke() {
        igra?.zaustavi()
        timerKraj = 0
        ponuda = PonudaStanje()
        ulog = 0
        prednost = 0
        preskociVidljiv = false
        plocaVidljiva = false
        lovTrakaVidljiva = false
        faza = SoloIgra.POCETAK
        strana = 0
        pojedTocnih = 0
    }

    fun odgovor(i: Int) { igra?.odgovor(i) }
    fun preskoci() { igra?.preskoci() }
    fun ponudaIzbor(k: Int) { igra?.ponudaIzbor(k) }

    fun zaustavi() {
        igra?.zaustavi()
    }

    // ============================================================
    //  SoloIgra.Sat
    // ============================================================
    override fun sada(): Long = SystemClock.uptimeMillis()
    override fun odgodi(r: Runnable, ms: Long) { glavni.postDelayed(r, ms) }

    // ============================================================
    //  SoloIgra.Pozornica
    // ============================================================
    override fun prikaziPitanje(pit: Pit, pod: String) {
        strana = 1
        val ig = igra
        val f = ig?.faza ?: SoloIgra.POJED
        faza = f
        this.pit = pit
        this.pod = pod
        // Zrcali broj točnih iz motora igre (3D studio i ponuda čitaju ovaj state).
        pojedTocnih = ig?.pojedTocnih ?: 0
        ponuda = ponuda.copy(vidljiva = false)
        opcijeVidljive = true
        opcije = List(3) { i -> OpcijaStanje(SoloIgra.L[i] + "   " + pit.opts[i], StilOpcije.NORMALNO, true) }
        preskociVidljiv = (f == SoloIgra.POJED)
        plocaVidljiva = (f == SoloIgra.PLOCA_PITANJA || f == SoloIgra.LOVAC_PITANJE)
        plocaPoljaVidljiva = (f == SoloIgra.PLOCA_PITANJA)
        lovTrakaVidljiva = (f == SoloIgra.LOVAC_PITANJE)
        status = ""
        statusDobro = true
        govoriPitanje(pit)
    }

    private fun govoriPitanje(pit: Pit) {
        if (!citaj) return
        val f = igra?.faza ?: SoloIgra.POJED
        // Brže u brzopoteznim rundama (60 s pojedinačno, 120 s ekipa), normalno na ploči i u lovčevoj potjeri.
        val brzina = if (f == SoloIgra.POJED || f == SoloIgra.EKIPA) Tts.BRZINA_BRZA else Tts.BRZINA_NORMALNA
        // U lovčevoj potjeri opcije se ne čitaju (igrač ih ne može birati, Lovac odgovara brzo).
        val opcije = if (citajOpcije && f != SoloIgra.LOVAC_PITANJE) pit.opts.toList() else null
        tts.izgovoriPitanje(pit.q, opcije, brzina, true)
    }

    fun prekiniGovor() { tts.zaustavi() }

    override fun oznaciOdabrano(i: Int) {
        Zvukovi.sviraj(Zvukovi.Vrsta.ODABIR)
        opcije = opcije.mapIndexed { j, o ->
            o.copy(stil = if (j == i) StilOpcije.ODABRANO else o.stil, omogucena = false)
        }
    }

    override fun oznaciOpcije(pit: Pit, igOdg: Int, tocan: Int, lovOdg: Int) {
        if (tocan >= 0 && igOdg >= 0) Zvukovi.sviraj(if (igOdg == tocan) Zvukovi.Vrsta.TOCNO else Zvukovi.Vrsta.NETOCNO)
        opcije = List(3) { j ->
            val jeTocan = (tocan >= 0 && j == tocan)
            val jeIg = (igOdg >= 0 && j == igOdg && !jeTocan)
            val jeLov = (lovOdg >= 0 && j == lovOdg)
            val tekst = SoloIgra.L[j] + "   " + pit.opts[j] + (if (jeLov) "   😈" else "")
            val stil = when {
                jeTocan -> StilOpcije.TOCNO
                jeIg || jeLov -> StilOpcije.NETOCNO
                else -> StilOpcije.PRIGUSENO
            }
            OpcijaStanje(tekst, stil, false)
        }
    }

    override fun opcijeZaPushback(pit: Pit, lovOdg: Int) {
        opcije = List(3) { j ->
            val tekst = SoloIgra.L[j] + "   " + pit.opts[j] + (if (j == lovOdg) "   😈" else "")
            OpcijaStanje(tekst, if (j == lovOdg) StilOpcije.LOVAC else StilOpcije.NORMALNO, true)
        }
        opcijeVidljive = true
        Zvukovi.sviraj(Zvukovi.Vrsta.ALARM)
    }

    override fun opcijeZakljucaj() {
        opcije = opcije.map { it.copy(stil = StilOpcije.PRIGUSENO, omogucena = false) }
    }

    override fun status(tekst: String, dobro: Boolean) {
        status = tekst
        statusDobro = dobro
        if (dobro && igra?.faza == SoloIgra.PLOCA_ISHOD) Zvukovi.sviraj(Zvukovi.Vrsta.PROSAO)
    }

    override fun timer(krajMs: Long, sakrijNaNulu: Boolean) {
        timerKraj = krajMs
        timerSakrij = sakrijNaNulu
    }

    override fun ploca(igPoz: Int, lovPoz: Int) {
        if (igra?.faza == SoloIgra.PLOCA_REVEAL) {
            if (igPoz > plocaIg) Zvukovi.sviraj(Zvukovi.Vrsta.KORAK, 500)
            if (lovPoz > plocaLov) Zvukovi.sviraj(Zvukovi.Vrsta.LOVAC, 900)
        }
        plocaIg = igPoz
        plocaLov = lovPoz
    }

    override fun lovac(lovPoz: Int, koraci: Int) {
        if (lovPoz > this.lovPoz) Zvukovi.sviraj(Zvukovi.Vrsta.LOVAC)
        this.lovPoz = lovPoz
        this.koraci = koraci
    }

    override fun ponuda(zarada: Int, niza: Int, srednja: Int, visa: Int, tocnih: Int) {
        strana = 1
        faza = SoloIgra.PONUDA
        Zvukovi.sviraj(Zvukovi.Vrsta.PONUDA)
        pojedTocnih = tocnih
        opcijeVidljive = false
        preskociVidljiv = false
        plocaVidljiva = false
        lovTrakaVidljiva = false
        status = ""
        ponuda = PonudaStanje(
            vidljiva = true,
            gumbi = listOf(
                "NIŽA PONUDA · 4 koraka prednosti\n" + SoloIgra.novac(niza),
                "OSVOJENI IZNOS · 3 koraka prednosti\n" + SoloIgra.novac(srednja),
                "VIŠA PONUDA · 2 koraka prednosti\n" + SoloIgra.novac(visa)
            ),
            omoguceni = listOf(true, true, true),
            odabran = -1,
            pod = "Osvojio/la si ${SoloIgra.novac(zarada)} ($tocnih točnih). Što biraš?"
        )
    }

    override fun ponudaOdabrana(izbor: Int, ulog: Int, prednost: Int) {
        this.ulog = ulog
        this.prednost = prednost
        Zvukovi.sviraj(Zvukovi.Vrsta.ODABIR)
        ponuda = ponuda.copy(
            omoguceni = List(3) { false },
            odabran = izbor,
            pod = "Odabrano: ${SoloIgra.IZBOR_NAZIV[izbor]} → ${SoloIgra.novac(ulog)} · $prednost koraka prednosti"
        )
    }

    override fun gotovo(pobjeda: Boolean, iznos: Int, pod: String, statistika: String) {
        strana = 2
        faza = SoloIgra.KRAJ
        krajPobjeda = pobjeda
        Zvukovi.sviraj(if (pobjeda) Zvukovi.Vrsta.POBJEDA else Zvukovi.Vrsta.UHVACEN)
        krajPod = pod
        krajIznos = if (pobjeda) "Osvojio/la si ${SoloIgra.novac(iznos)}" else "Nema nagrade ovaj put."
        krajStat = statistika
    }

    override fun govori(tekst: String) {
        if (citaj) tts.izgovori(tekst)
    }

    override fun zaustaviGovor() {
        tts.zaustavi()
    }
}
