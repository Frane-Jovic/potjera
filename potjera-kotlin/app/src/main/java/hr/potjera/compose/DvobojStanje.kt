package hr.potjera.compose

import android.content.res.AssetManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import hr.potjera.Json
import hr.potjera.PotjeraServer
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Jedan igrač u dvoboju (2–4 igrača). */
data class DvobojIgrac(
    val ime: String = "IGRAČ",
    val token: String = "",
    val polje: Int = 0,
    val tocni: Int = 0,
    val pitanja: Int = 0
)

/**
 * DVODOJ — 2 do 4 igrača, BEZ Lovca.
 *
 * Svi igrači odgovaraju na ISTO pitanje u isto vrijeme:
 *  - pitanje traje 20 sekundi,
 *  - kad PRVI igrač odgovori, ostali imaju još 5 sekundi (ili dok svi ne odgovore),
 *  - svaki točan odgovor = +1 polje na ploči (0..30),
 *  - igra ima 30 pitanja: nakon 30. pitanja pobjeđuje igrač s najviše točnih odgovora
 *    (ako je izjednačeno, igraju se dodatna pitanja dok jedan ne bude strogo ispred),
 *  - ako netko skupi svih 30 točnih (dođe do polja 30), igra odmah završava.
 *
 * Dva načina rada:
 *  - lokalno (na jednom uređaju, 2–4 igrača odgovaraju redom na istom ekranu),
 *  - TV domaćin: TV pokreće mali HTTP poslužitelj ([DvobojServer]) i prikazuje adresu;
 *    igrači se mobitelima (browser, ista Wi-Fi) pridružuju preko stranice dvoboj.html
 *    i svatko odgovara na svom mobitelu.
 */
class DvobojStanje(private val assets: AssetManager, private val tts: Tts) {

    companion object {
        const val POCETAK = 0
        const val PITANJE = 1
        const val REVEAL = 2
        const val KRAJ = 3

        const val CILJ = 30              // polja na ploči 0..30 = broj točnih odgovora
        const val MAX_PITANJA = 30       // igra ima 30 pitanja (nakon toga odlučuje zbroj)
        const val MAX_IGRACA = 4
        const val SEK_PITANJE = 20000L       // vrijeme za prvi odgovor
        const val SEK_NAKON_PRVIH = 5000L    // vrijeme za ostale nakon prvog odgovora
        const val SEK_REVEAL = 3000L
        const val SEK_KRAJ = 2800L
        const val PORT_OD = 8100
        const val PORT_DO = 8109

        /** Emoji oznake igrača po redu (odgovaraju bojama tokena na 3D ploči: zeleni, crveni, žuti, ljubičasti). */
        val BOJE = arrayOf("🟢", "🔴", "🟡", "🟣")
        val TOKEN_ZNAKOVI = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }

    private val glavni = Handler(Looper.getMainLooper())
    private val rnd = Random()
    private var bazen: Pitanja.Bazen? = null
    private var zadatak: Runnable? = null
    private var server: DvobojServer? = null

    // ---- ekran / postavke ----
    var strana by mutableStateOf(0)          // 0 = početak/lobby, 1 = igra, 2 = kraj
    var ucitava by mutableStateOf(false)
    var ucitano by mutableStateOf(false)
    var greska by mutableStateOf<String?>(null)
    var citaj by mutableStateOf(true)
    var citajOpcije by mutableStateOf(true)
    var lokalnoBroj by mutableStateOf(2)     // broj igrača u lokalnom dvoboju (2–4)

    // ---- TV domaćin ----
    var tvHost by mutableStateOf(false)
    var serverUrl by mutableStateOf<String?>(null)
    var serverGreska by mutableStateOf<String?>(null)

    // ---- stanje igre ----
    var igraci by mutableStateOf(
        listOf(DvobojIgrac("IGRAČ 1"), DvobojIgrac("IGRAČ 2"))
    )
    var faza by mutableStateOf(POCETAK)
    var odgovori by mutableStateOf(List(0) { -1 })  // odabrana opcija po igraču (-1 = još nije odgovorio / isteklo)
    var prviOdgovor by mutableStateOf(-1)           // indeks igrača koji je prvi odgovorio (-1 = nitko)
    var pit by mutableStateOf<Pit?>(null)
    var opcije by mutableStateOf(List(3) { OpcijaStanje() })
    var status by mutableStateOf("")
    var statusDobro by mutableStateOf(true)
    var timerKraj by mutableStateOf(0L)             // trenutni rok za odgovore (uptimeMillis)
    var brojPitanja by mutableStateOf(0)            // redni broj pitanja u igri (1..30, pa produžetak)
    var pobjednik by mutableStateOf(-1)

    fun ime(igrac: Int): String = igraci.getOrNull(igrac)?.ime ?: "IGRAČ ${igrac + 1}"

    /** Ime za TTS („IGRAČ 2" -> „Igrač 2"; „ante" -> „Ante"). */
    fun imeGovor(igrac: Int): String {
        val s = ime(igrac).trim()
        return if (s.isEmpty()) "Igrač ${igrac + 1}" else s.lowercase().replaceFirstChar { it.uppercase() }
    }

    fun polje(igrac: Int): Int = igraci.getOrNull(igrac)?.polje ?: 0
    fun tocno(igrac: Int): Int = igraci.getOrNull(igrac)?.tocni ?: 0
    fun pitanja(igrac: Int): Int = igraci.getOrNull(igrac)?.pitanja ?: 0

    /** Odgovor pojedinog igrača na trenutno pitanje (-1 = nije odgovorio). */
    fun odgovor(igrac: Int): Int = odgovori.getOrElse(igrac) { -1 }

    /** Rezultat za veliki ekran, npr. „0 : 0" ili „2 : 1 : 0". */
    fun iznos3d(): String = if (igraci.isEmpty()) "0 : 0" else igraci.joinToString(" : ") { it.polje.toString() }

    /** Ima li netko strogo najviše polja? */
    fun imaVodstvo(): Boolean {
        if (igraci.size < 2) return false
        val naj = igraci.maxOf { it.polje }
        return igraci.count { it.polje == naj } == 1
    }

    /** Ko je u vodstvu (za veliki ekran i HUD). */
    fun vodstvo(): String {
        if (igraci.isEmpty()) return "IZJEDNAČENO"
        val naj = igraci.maxOf { it.polje }
        val vode = igraci.indices.filter { igraci[it].polje == naj }
        if (naj == 0) return "IZJEDNAČENO"
        if (vode.size == 1) {
            val i = vode[0]
            val drugi = igraci.indices.filter { it != i }.maxOfOrNull { igraci[it].polje } ?: 0
            return "VODI ${igraci[i].ime}  (+${naj - drugi})"
        }
        return "IZJEDNAČENO  " + igraci.joinToString(" : ") { it.polje.toString() }
    }

    /** Lokalni dvoboj: koji igrač je sljedeći na potezu (prvi koji još nije odgovorio), ili -1. */
    fun sljedeciIgrace(): Int = odgovori.indexOfFirst { it < 0 }

    /** Može li ovaj igrač sada odgovoriti? */
    fun mozeOdgovoriti(igrac: Int): Boolean =
        strana == 1 && faza == PITANJE && igrac in igraci.indices &&
            igrac < odgovori.size && odgovori[igrac] < 0 &&
            timerKraj > 0 && SystemClock.uptimeMillis() < timerKraj

    fun igracPoTokenu(token: String?): Int {
        if (token.isNullOrEmpty()) return -1
        return igraci.indexOfFirst { it.token.isNotEmpty() && it.token == token }
    }

    fun prekiniGovor() { tts.zaustavi() }

    // ============================================================
    //  Učitavanje pitanja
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
                    bazen = Pitanja.Bazen(sva, rnd)
                    ucitano = true
                    ucitava = false
                }
            } catch (e: Exception) {
                glavni.post {
                    greska = e.message ?: "Greška pri učitavanju pitanja"
                    ucitava = false
                }
            }
        }, "potjera-dvoboj").start()
    }

    // ============================================================
    //  Načini rada
    // ============================================================
    /** Lokalni dvoboj na ovom uređaju (2–4 igrača odgovaraju redom na istom ekranu). */
    fun pokreniLokalno() {
        if (tvHost) zaustaviPosluzitelj()
        tvHost = false
        serverUrl = null
        serverGreska = null
        igraci = List(lokalnoBroj.coerceIn(2, MAX_IGRACA)) { DvobojIgrac("IGRAČ ${it + 1}") }
        strana = 0
        faza = POCETAK
        pit = null
        odgovori = List(igraci.size) { -1 }
        prviOdgovor = -1
        status = ""
        pobjednik = -1
        brojPitanja = 0
        timerKraj = 0
        if (!ucitano && !ucitava) ucitaj()
        novaIgra()
    }

    /** TV kao domaćin: pokreće HTTP poslužitelj i čeka da se igrači pridruže mobitelima. */
    fun pokreniTvHost() {
        if (tvHost && (server != null || serverUrl != null || serverGreska != null)) return
        otkaziZadatak()
        tts.zaustavi()
        faza = POCETAK
        strana = 0
        pit = null
        odgovori = emptyList()
        prviOdgovor = -1
        status = ""
        pobjednik = -1
        brojPitanja = 0
        timerKraj = 0
        igraci = emptyList()
        tvHost = true
        serverUrl = null
        serverGreska = null
        if (!ucitano && !ucitava) ucitaj()
        Thread({
            val ip = try { PotjeraServer.lanIp() } catch (_: Exception) { "127.0.0.1" }
            var napravljen: DvobojServer? = null
            var port = PORT_OD
            var zadnjaGreska: String? = null
            for (p in PORT_OD..PORT_DO) {
                val s = DvobojServer(this, assets, p)
                if (s.start()) {
                    napravljen = s
                    port = p
                    break
                }
                zadnjaGreska = "Ni jedan port ($PORT_OD–$PORT_DO) nije slobodan"
            }
            val ds = napravljen
            glavni.post {
                if (!tvHost) {
                    try { ds?.stop() } catch (_: Exception) { }
                    return@post
                }
                if (ds == null) {
                    serverGreska = zadnjaGreska ?: "Ne mogu pokrenuti poslužitelj"
                    serverUrl = null
                } else {
                    server = ds
                    serverUrl = "http://$ip:$port"
                }
            }
        }, "potjera-dvoboj-server").start()
    }

    private fun zaustaviPosluzitelj() {
        try { server?.stop() } catch (_: Exception) { }
        server = null
        serverUrl = null
        serverGreska = null
    }

    // ============================================================
    //  Upravljanje igrom
    // ============================================================
    fun novaIgra() {
        if (!ucitano) return
        if (igraci.size < 2) return
        otkaziZadatak()
        tts.zaustavi()
        igraci = igraci.map { it.copy(polje = 0, tocni = 0, pitanja = 0) }
        pobjednik = -1
        brojPitanja = 0
        odgovori = List(igraci.size) { -1 }
        prviOdgovor = -1
        strana = 1
        Zvukovi.sviraj(Zvukovi.Vrsta.START)
        sljedecePitanje()
    }

    /** Povratak na početak / lobby. U TV načinu zadržava pridružene igrače; lokalno vraća 2–4 igrača. */
    fun promijeniPostavke() {
        otkaziZadatak()
        tts.zaustavi()
        timerKraj = 0
        faza = POCETAK
        strana = 0
        pit = null
        odgovori = List(igraci.size) { -1 }
        prviOdgovor = -1
        status = ""
        statusDobro = true
        pobjednik = -1
        brojPitanja = 0
        if (tvHost) {
            igraci = igraci.map { it.copy(polje = 0, tocni = 0, pitanja = 0) }
        } else {
            igraci = List(lokalnoBroj.coerceIn(2, MAX_IGRACA)) { DvobojIgrac("IGRAČ ${it + 1}") }
        }
        odgovori = List(igraci.size) { -1 }
    }

    /** TV lobby: ukloni sve pridružene igrače (npr. ako je netko ušao greškom). */
    fun ocistiIgrace() {
        if (!tvHost || strana != 0) return
        igraci = emptyList()
        odgovori = emptyList()
    }

    /** TV lobby: ukloni jednog igrača. */
    fun ukloniIgraca(indeks: Int) {
        if (!tvHost || strana != 0) return
        if (indeks !in igraci.indices) return
        igraci = igraci.filterIndexed { i, _ -> i != indeks }
    }

    fun zaustavi() {
        otkaziZadatak()
        tts.zaustavi()
        zaustaviPosluzitelj()
        tvHost = false
        strana = 0
        faza = POCETAK
        pit = null
        odgovori = emptyList()
        prviOdgovor = -1
        status = ""
        pobjednik = -1
        brojPitanja = 0
        timerKraj = 0
    }

    /** Lokalni dvoboj: preskoči trenutno pitanje (bez bodova) i prijeđi na sljedeće. */
    fun preskoci() {
        if (tvHost || strana != 1 || faza != PITANJE) return
        otkaziZadatak()
        tts.zaustavi()
        sljedecePitanje()
    }

    /** Lokalni dvoboj: dodijeli odgovor sljedećem igraču koji još nije odgovorio. */
    fun odaberiLokalno(i: Int) {
        if (tvHost) return
        if (strana != 1 || faza != PITANJE || i !in 0..2) return
        val idx = odgovori.indexOfFirst { it < 0 }
        if (idx < 0) return
        odaberi(idx, i)
    }

    /** Odgovor zadanog igrača (mobitel preko poslužitelja ili lokalni dvoboj). */
    fun odaberi(igrac: Int, i: Int) {
        if (strana != 1 || faza != PITANJE) return
        if (igrac !in igraci.indices || igrac >= odgovori.size) return
        if (i !in 0..2) return
        if (odgovori[igrac] >= 0) return
        val sada = SystemClock.uptimeMillis()
        if (timerKraj <= 0 || sada >= timerKraj) return
        val novi = odgovori.toMutableList()
        novi[igrac] = i
        odgovori = novi
        Zvukovi.sviraj(Zvukovi.Vrsta.ODABIR)
        if (prviOdgovor < 0) {
            // Prvi odgovor: ostali imaju još točno 5 sekundi (ili dok svi ne odgovore).
            prviOdgovor = igrac
            timerKraj = sada + SEK_NAKON_PRVIH
            poslije(SEK_NAKON_PRVIH + 60L) { if (faza == PITANJE && strana == 1) isteklo() }
        }
        if (novi.all { it >= 0 }) {
            // Svi su odgovorili — odmah rješenje.
            otkaziZadatak()
            tts.zaustavi()
            zavrsiPitanje()
        }
    }

    /** Poziva se kad istekne vrijeme za odgovore (20 s za prvog, 5 s za ostale). */
    fun isteklo() {
        if (strana != 1 || faza != PITANJE) return
        otkaziZadatak()
        tts.zaustavi()
        zavrsiPitanje()
    }

    // ============================================================
    //  Interno
    // ============================================================
    private fun sljedecePitanje() {
        if (igraci.size < 2) { promijeniPostavke(); return }
        val p = bazen?.sljedece()
        if (p == null) {
            promijeniPostavke()
            return
        }
        brojPitanja++
        igraci = igraci.map { it.copy(pitanja = it.pitanja + 1) }
        odgovori = List(igraci.size) { -1 }
        prviOdgovor = -1
        faza = PITANJE
        pit = p
        status = ""
        statusDobro = true
        opcije = List(3) { i -> OpcijaStanje(SoloIgra.L[i] + "   " + p.opts[i], StilOpcije.NORMALNO, true) }
        timerKraj = SystemClock.uptimeMillis() + SEK_PITANJE
        poslije(SEK_PITANJE + 60L) { if (faza == PITANJE && strana == 1) isteklo() }
        govoriPitanje(p)
    }

    private fun govoriPitanje(p: Pit) {
        if (!citaj) return
        val opcije = if (citajOpcije) p.opts.toList() else null
        tts.izgovoriPitanje(p.q, opcije, Tts.BRZINA_NORMALNA, true)
    }

    /** Rješenje pitanja: bodovanje, prikaz rezultata i odluka o pobjedniku / sljedećem pitanju. */
    private fun zavrsiPitanje() {
        if (faza != PITANJE) return
        val p = pit ?: return
        val odg = odgovori
        igraci = igraci.mapIndexed { idx, g ->
            val a = odg.getOrElse(idx) { -1 }
            if (a == p.a) g.copy(polje = g.polje + 1, tocni = g.tocni + 1) else g
        }
        faza = REVEAL
        timerKraj = 0
        var biloTocnih = false
        val dijelovi = ArrayList<String>(igraci.size + 1)
        dijelovi.add("Točno je ${SoloIgra.L[p.a]}) ${p.opts[p.a]}")
        for ((idx, g) in igraci.withIndex()) {
            val a = odg.getOrElse(idx) { -1 }
            dijelovi.add(
                when {
                    a == p.a -> { biloTocnih = true; "✅ ${g.ime} +1" }
                    a < 0 -> "⌛ ${g.ime}"
                    else -> "❌ ${g.ime}"
                }
            )
        }
        status = dijelovi.joinToString("  ·  ")
        statusDobro = biloTocnih
        Zvukovi.sviraj(if (biloTocnih) Zvukovi.Vrsta.TOCNO else Zvukovi.Vrsta.NETOCNO)
        osvjeziOpcije(p, odg)

        val naj = igraci.maxOf { it.polje }
        val vode = igraci.indices.filter { igraci[it].polje == naj }
        // Kraj: netko je skupio svih 30 točnih (polje 30) ili je odigrano 30 pitanja i netko je strogo na vrhu.
        // Ako je izjednačeno na vrhu nakon 30. pitanja, igraju se dodatna pitanja (produžetak).
        val odluceno = vode.size == 1 && (naj >= CILJ || brojPitanja >= MAX_PITANJA)
        if (odluceno) {
            val pobj = vode[0]
            tts.izgovori("Točno je ${SoloIgra.L[p.a]}) ${p.opts[p.a]}. ${imeGovor(pobj)} pobjeđuje!")
            poslije(SEK_KRAJ) { zavrsi(pobj, prekiniGovor = false) }
        } else {
            tts.izgovori("Točno je ${SoloIgra.L[p.a]}) ${p.opts[p.a]}.")
            poslije(SEK_REVEAL) { if (strana == 1 && faza == REVEAL) sljedecePitanje() }
        }
    }

    private fun osvjeziOpcije(p: Pit, odg: List<Int>) {
        val pogresni = odg.filter { it in 0..2 && it != p.a }.toSet()
        opcije = List(3) { j ->
            val stil = when {
                j == p.a -> StilOpcije.TOCNO
                j in pogresni -> StilOpcije.NETOCNO
                else -> StilOpcije.PRIGUSENO
            }
            OpcijaStanje(SoloIgra.L[j] + "   " + p.opts[j], stil, false)
        }
    }

    private fun zavrsi(igrac: Int, prekiniGovor: Boolean = true) {
        otkaziZadatak()
        if (prekiniGovor) tts.zaustavi()
        pobjednik = igrac
        Zvukovi.sviraj(Zvukovi.Vrsta.POBJEDA)
        faza = KRAJ
        strana = 2
        timerKraj = 0
    }

    private fun otkaziZadatak() {
        zadatak?.let { glavni.removeCallbacks(it) }
        zadatak = null
    }

    private fun poslije(ms: Long, radnja: () -> Unit) {
        otkaziZadatak()
        val r = Runnable { zadatak = null; radnja() }
        zadatak = r
        glavni.postDelayed(r, ms)
    }

    // ============================================================
    //  Premosnik za pozive s poslužiteljskih dretvi na glavnu dretvu
    // ============================================================
    fun <T> naGlavnom(radnja: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return radnja()
        val latch = CountDownLatch(1)
        var rezultat: T? = null
        val poslano = glavni.post {
            try {
                rezultat = radnja()
            } catch (_: Exception) {
            } finally {
                latch.countDown()
            }
        }
        if (!poslano) return null
        return try {
            if (latch.await(3, TimeUnit.SECONDS)) rezultat else null
        } catch (_: InterruptedException) {
            null
        }
    }

    // ============================================================
    //  JSON API za mobitele (dvoboj.html)
    // ============================================================
    private fun noviToken(): String {
        while (true) {
            val sb = StringBuilder(6)
            repeat(6) { sb.append(TOKEN_ZNAKOVI[rnd.nextInt(TOKEN_ZNAKOVI.length)]) }
            val t = sb.toString()
            if (igraci.none { it.token == t }) return t
        }
    }

    fun pridruziJson(imeUlaz: String?): String {
        if (!tvHost) return "{\"ok\":false,\"greska\":\"TV nije domaćin igre\"}"
        if (strana != 0) return "{\"ok\":false,\"greska\":\"Igra je već počela\"}"
        if (igraci.size >= MAX_IGRACA) return "{\"ok\":false,\"greska\":\"Igra je puna (najviše $MAX_IGRACA igrača)\"}"
        var imeCist = (imeUlaz ?: "").trim().replace(Regex("\\s+"), " ").take(14)
        if (imeCist.isEmpty()) imeCist = "IGRAČ ${igraci.size + 1}"
        if (igraci.any { it.ime.equals(imeCist, ignoreCase = true) }) {
            var n = 2
            while (igraci.any { it.ime.equals("$imeCist $n", ignoreCase = true) }) n++
            imeCist = "$imeCist $n".take(16)
        }
        val token = noviToken()
        igraci = igraci + DvobojIgrac(ime = imeCist, token = token)
        Zvukovi.sviraj(Zvukovi.Vrsta.ULAZ)
        val idx = igraci.size - 1
        return "{\"ok\":true,\"token\":${Json.esc(token)},\"ime\":${Json.esc(imeCist)},\"index\":$idx,\"max\":$MAX_IGRACA}"
    }

    fun stanjeJson(token: String?): String {
        val moj = igracPoTokenu(token)
        val p = pit
        val f = faza
        val sada = SystemClock.uptimeMillis()
        val prikaziPitanje = p != null && strana == 1 && (f == PITANJE || f == REVEAL)
        val otkriveno = f == REVEAL || f == KRAJ
        val preostalo = if (strana == 1 && f == PITANJE && timerKraj > 0) {
            (timerKraj - sada).coerceAtLeast(0L)
        } else 0L
        val moze = mozeOdgovoriti(moj)
        val sb = StringBuilder(900)
        sb.append('{')
        sb.append("\"strana\":").append(strana).append(',')
        sb.append("\"faza\":").append(f).append(',')
        sb.append("\"mojIndex\":").append(moj).append(',')
        sb.append("\"moze\":").append(if (moze) "true" else "false").append(',')
        sb.append("\"mojOdgovor\":").append(if (moj >= 0) odgovor(moj) else -1).append(',')
        sb.append("\"prviOdgovor\":").append(if (f == PITANJE) prviOdgovor else -1).append(',')
        sb.append("\"prviIme\":").append(Json.esc(if (f == PITANJE && prviOdgovor in igraci.indices) igraci[prviOdgovor].ime else "")).append(',')
        sb.append("\"zadnjaSansa\":").append(if (f == PITANJE && prviOdgovor >= 0) "true" else "false").append(',')
        sb.append("\"tvHost\":").append(if (tvHost) "true" else "false").append(',')
        sb.append("\"max\":").append(MAX_IGRACA).append(',')
        sb.append("\"cilj\":").append(CILJ).append(',')
        sb.append("\"brojPitanja\":").append(brojPitanja).append(',')
        sb.append("\"maxPitanja\":").append(MAX_PITANJA).append(',')
        sb.append("\"pitanje\":").append(if (prikaziPitanje) Json.esc(p!!.q) else "null").append(',')
        sb.append("\"opcije\":[")
        if (prikaziPitanje) {
            for (j in 0..2) {
                if (j > 0) sb.append(',')
                sb.append(Json.esc(p!!.opts[j]))
            }
        }
        sb.append("],")
        sb.append("\"odgovori\":[")
        for (i in igraci.indices) {
            if (i > 0) sb.append(',')
            sb.append(odgovor(i))
        }
        sb.append("],")
        sb.append("\"tocan\":").append(if (otkriveno && p != null) p.a else -1).append(',')
        sb.append("\"status\":").append(Json.esc(status)).append(',')
        sb.append("\"statusDobro\":").append(if (statusDobro) "true" else "false").append(',')
        sb.append("\"preostaloMs\":").append(preostalo).append(',')
        sb.append("\"vodstvo\":").append(Json.esc(vodstvo())).append(',')
        sb.append("\"imaVodstvo\":").append(if (imaVodstvo()) "true" else "false").append(',')
        sb.append("\"pobjednik\":").append(pobjednik).append(',')
        sb.append("\"igraci\":[")
        for ((idx, g) in igraci.withIndex()) {
            if (idx > 0) sb.append(',')
            sb.append("{\"ime\":").append(Json.esc(g.ime))
            sb.append(",\"polje\":").append(g.polje)
            sb.append(",\"tocni\":").append(g.tocni)
            sb.append(",\"pitanja\":").append(g.pitanja)
            sb.append(",\"odgovorio\":").append(if (idx < odgovori.size && odgovori[idx] >= 0) "true" else "false")
            sb.append(",\"prvi\":").append(if (f == PITANJE && idx == prviOdgovor) "true" else "false")
            sb.append(",\"ja\":").append(if (idx == moj) "true" else "false")
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun odgovorJson(token: String?, i: Int): String {
        val moj = igracPoTokenu(token)
        if (moj < 0) return "{\"ok\":false,\"greska\":\"Nepoznat igrač — pridruži se ponovno\"}"
        if (strana != 1 || faza != PITANJE) return "{\"ok\":false,\"greska\":\"Nije vrijeme za odgovor\"}"
        if (moj < odgovori.size && odgovori[moj] >= 0) return "{\"ok\":false,\"greska\":\"Već si odgovorio\"}"
        if (!mozeOdgovoriti(moj)) return "{\"ok\":false,\"greska\":\"Vrijeme je isteklo\"}"
        if (i !in 0..2) return "{\"ok\":false,\"greska\":\"Neispravan odgovor\"}"
        odaberi(moj, i)
        if (moj < odgovori.size && odgovori[moj] == i) return "{\"ok\":true}"
        return "{\"ok\":false,\"greska\":\"Odgovor nije zabilježen\"}"
    }

    fun pocniJson(token: String?): String {
        if (!tvHost) return "{\"ok\":false,\"greska\":\"TV nije domaćin igre\"}"
        if (strana != 0) return "{\"ok\":false,\"greska\":\"Igra je već počela\"}"
        if (igracPoTokenu(token) < 0) return "{\"ok\":false,\"greska\":\"Nisi pridružen igri\"}"
        if (igraci.size < 2) return "{\"ok\":false,\"greska\":\"Potrebna su barem 2 igrača\"}"
        if (!ucitano) return "{\"ok\":false,\"greska\":\"Pitanja se još učitavaju\"}"
        novaIgra()
        return "{\"ok\":true}"
    }
}
