package hr.potjera.compose

import java.util.Locale
import java.util.Random

/**
 * SOLO POTJERA — cijela logika igre jednog igrača protiv AI Lovca (Kotlin, bez Android ovisnosti).
 *
 * Tijek (kao u showu):
 *   1) POJEDINAČNA IGRA — 60 s (brzo 30 s), A/B/C, svaki točan = 500 €
 *   2) PONUDA LOVCA — niža (4 koraka) / osvojeni iznos (3) / viša (2)
 *   3) PLOČA POTJERE — isto pitanje za tebe i Lovca; tko prvi odgovori, drugi ima 5 s;
 *      točan = +1 polje; izlaz je polje 7; ako Lovac dođe do tvog polja (ili pređe) — uhvaćen si
 *   4) ZAVRŠNA POTJERA — ti 120 s (koraci = 1 + točni), zatim Lovac 120 s juri do tvog broja koraka;
 *      na njegov promašaj imaš 5 s za odgovor i Lovcu se oduzima 1 korak (sat tada stoji).
 */
class SoloIgra(
    private val bazen: Pitanja.Bazen,
    private val sat: Sat,
    private val poz: Pozornica,
    private val rnd: Random
) {
    interface Sat {
        fun sada(): Long
        fun odgodi(r: Runnable, ms: Long)
    }

    interface Pozornica {
        fun prikaziPitanje(pit: Pit, pod: String)
        fun oznaciOdabrano(i: Int)
        fun oznaciOpcije(pit: Pit, igOdg: Int, tocan: Int, lovOdg: Int)
        fun opcijeZaPushback(pit: Pit, lovOdg: Int)
        fun opcijeZakljucaj()
        fun status(tekst: String, dobro: Boolean)
        fun timer(krajMs: Long, sakrijNaNulu: Boolean)
        fun ploca(igPoz: Int, lovPoz: Int)
        fun lovac(lovPoz: Int, koraci: Int)
        fun ponuda(zarada: Int, niza: Int, srednja: Int, visa: Int, tocnih: Int)
        fun ponudaOdabrana(izbor: Int, ulog: Int, prednost: Int)
        fun gotovo(pobjeda: Boolean, iznos: Int, pod: String, statistika: String)
        fun govori(tekst: String)
        fun zaustaviGovor()
    }

    companion object {
        const val POCETAK = 0
        const val POJED = 1
        const val PONUDA = 2
        const val PLOCA_PITANJA = 3
        const val PLOCA_REVEAL = 4
        const val PLOCA_ISHOD = 5
        const val EKIPA = 6
        const val EKIPA_ISHOD = 7
        const val LOVAC_PITANJE = 8
        const val LOVAC_PUSHBACK = 9
        const val LOVAC_REVEAL = 10
        const val KRAJ = 11

        const val NEMA = -2
        const val CILJ = 7
        const val POENI = 500
        val PREDNOST = intArrayOf(4, 3, 2)
        val IZBOR_NAZIV = arrayOf("niža ponuda", "osvojeni iznos", "viša ponuda")
        val L = arrayOf("A", "B", "C")

        val TEZ_PROC = intArrayOf(45, 60, 75, 90)
        val TEZ_OD = arrayOf(longArrayOf(4000, 9000), longArrayOf(3000, 8000), longArrayOf(2500, 6500), longArrayOf(1500, 4500))
        val FIN_PROC = intArrayOf(50, 64, 78, 90)
        val FIN_OD = arrayOf(longArrayOf(3200, 5600), longArrayOf(2400, 4800), longArrayOf(2000, 4000), longArrayOf(1600, 3400))
        val TEZ_NAZIV = arrayOf("Lagani", "Normalni", "Teški", "Legendarni")

        const val SEK_PLOCA_5 = 5000L
        const val SEK_PLOCA_PRVI = 30000L
        const val SEK_PUSHBACK = 5000L
        const val SEK_REVEAL = 2000L
        const val SEK_REVEAL_LOVAC = 900L
        const val SEK_REVEAL_PUSH = 1400L
        const val SEK_ISHOD = 1800L
        const val SEK_UVOD_LOVCA = 1600L
        const val TIK = 50L

        fun novac(n: Int): String = String.format(Locale.GERMANY, "%,d", n) + " €"
    }

    // ---------------- postavke / stanje ----------------
    var tezina: Int = 1
        private set
    var jeBrzo: Boolean = false
        private set

    var faza: Int = POCETAK
        private set
    private var radi = false
    private var tikZakazan = false

    var pit: Pit? = null
        private set
    var pojedTocnih: Int = 0
        private set
    private var pojedKraj = 0L
    private var cekaOdgovor = false

    private var ponudaZarada = 0
    private var ponudaNiza = 0
    private var ponudaSrednja = 0
    private var ponudaVisa = 0
    private var ponudaTocnih = 0
    private var ponudaCeka = false
    var izbor: Int = -1
        private set
    var ulog: Int = 0
        private set
    var prednost: Int = 0
        private set

    var plIgPoz: Int = 0
        private set
    var plLovPoz: Int = 0
        private set
    private var plRunda = 0
    private var igOdg = NEMA
    private var lovOdg = NEMA
    private var aiOpcija = 0
    private var prvi: String? = null
    private var plocaDeadline = 0L
    private var aiVrijeme = 0L
    var plocaProsao: Boolean = false
        private set

    var ekipaTocnih: Int = 0
        private set
    private var ekipaKraj = 0L
    private var ekipaCeka = false

    var koraci: Int = 0
        private set
    var finLovPoz: Int = 0
        private set
    private var aiOpcijaLovac = 0
    private var lovKraj = 0L
    private var pushKraj = 0L
    private var pushStart = 0L
    private var aiVrijemeLovac = 0L
    private var pushbackAktivna = false
    private var prelazDo = 0L

    fun postaviTezinu(i: Int) { if (i in 0..3) tezina = i }
    fun postaviTempo(brziTempo: Boolean) { jeBrzo = brziTempo }

    fun sekPojed(): Long = if (jeBrzo) 30000L else 60000L
    fun sekFinale(): Long = if (jeBrzo) 60000L else 120000L

    private fun drugiOdgovor(a: Int): Int {
        val r = rnd.nextInt(2)
        return if (r >= a) r + 1 else r
    }

    // ---------------- tik (jedan loop) ----------------
    private val tik = Runnable {
        tikZakazan = false
        if (!radi) return@Runnable
        tick()
        if (radi) zakaziTik()
    }

    private fun zakaziTik() {
        if (tikZakazan) return
        tikZakazan = true
        sat.odgodi(tik, TIK)
    }

    private fun tick() {
        val now = sat.sada()
        when (faza) {
            POJED -> {
                if (prelazDo > 0) {
                    if (now >= prelazDo) {
                        prelazDo = 0
                        if (now >= pojedKraj) zavrsiPojed() else sljedecePojedPitanje()
                    }
                } else if (cekaOdgovor && now >= pojedKraj) {
                    cekaOdgovor = false
                    zavrsiPojed()
                }
            }
            PONUDA -> if (prelazDo > 0 && now >= prelazDo) { prelazDo = 0; pocniPlocu() }
            PLOCA_PITANJA -> {
                val p = pit
                if (p != null) {
                    if (lovOdg == NEMA && now >= aiVrijeme) {
                        lovOdg = aiOpcija
                        if (prvi == null) {
                            prvi = "lovac"
                            plocaDeadline = now + SEK_PLOCA_5
                            poz.timer(plocaDeadline, true)
                            poz.status("⚡ Lovac je odgovorio prvi — imaš 5 SEKUNDI!", true)
                        }
                        if (igOdg != NEMA) { zavrsiPlocaRundu(now); return }
                    }
                    if (now >= plocaDeadline) {
                        if (igOdg == NEMA) igOdg = -1
                        if (lovOdg == NEMA) lovOdg = -1
                        zavrsiPlocaRundu(now)
                    }
                }
            }
            PLOCA_REVEAL -> if (now >= prelazDo) {
                prelazDo = 0
                if (plIgPoz >= CILJ) {
                    plocaProsao = true
                    faza = PLOCA_ISHOD
                    prelazDo = now + SEK_ISHOD
                    poz.status("🎉 Prošao/la si ploču! Ideš u završnu potjeru za " + novac(ulog) + ".", true)
                    poz.govori("Prošao si ploču! Ideš u završnu potjeru za " + ulog + " eura.")
                } else if (plLovPoz >= plIgPoz) {
                    plocaProsao = false
                    faza = PLOCA_ISHOD
                    prelazDo = now + SEK_ISHOD
                    poz.status("😈 Lovac te je uhvatio na ploči ($plLovPoz : $plIgPoz).", false)
                    poz.govori("Lovac te je uhvatio.")
                } else {
                    sljedecaPlocaRunda()
                }
            }
            PLOCA_ISHOD -> if (now >= prelazDo) {
                prelazDo = 0
                if (plocaProsao) pocniEkipu()
                else prikaziKraj(false, 0, "Lovac te je uhvatio na ploči ($plLovPoz : $plIgPoz).")
            }
            EKIPA -> {
                if (prelazDo > 0) {
                    if (now >= prelazDo) {
                        prelazDo = 0
                        if (now >= ekipaKraj) zavrsiEkipu() else sljedeceEkipaPitanje()
                    }
                } else if (ekipaCeka && now >= ekipaKraj) {
                    ekipaCeka = false
                    zavrsiEkipu()
                }
            }
            EKIPA_ISHOD -> if (now >= prelazDo) { prelazDo = 0; zapocniLovca() }
            LOVAC_PITANJE -> {
                if (now >= aiVrijemeLovac) { lovacOdgovara(now); return }
                if (now >= lovKraj) zavrsiLovca()
            }
            LOVAC_PUSHBACK -> if (now >= pushKraj) odgovorPushback(-1)
            LOVAC_REVEAL -> if (now >= prelazDo) {
                prelazDo = 0
                if (finLovPoz >= koraci) zavrsiLovca() else sljedecaRundaFinala()
            }
        }
    }

    // ---------------- upravljanje ----------------
    fun zaustavi() {
        radi = false
        faza = POCETAK
        poz.timer(0, false)
        poz.zaustaviGovor()
    }

    fun pokreni() {
        poz.zaustaviGovor()
        radi = true
        faza = POJED
        pojedTocnih = 0; pojedKraj = sat.sada() + sekPojed(); prelazDo = 0; cekaOdgovor = false
        ponudaCeka = false; izbor = -1; ulog = 0; prednost = 0
        plIgPoz = 0; plLovPoz = 0; plocaProsao = false; igOdg = NEMA; lovOdg = NEMA; prvi = null
        ekipaTocnih = 0; koraci = 0; finLovPoz = 0; pushbackAktivna = false
        poz.timer(pojedKraj, false)
        sljedecePojedPitanje()
        zakaziTik()
    }

    fun odgovor(i: Int) {
        if (i !in 0..2) return
        when (faza) {
            POJED -> odgovorPojed(i)
            PLOCA_PITANJA -> odgovorPloca(i)
            EKIPA -> odgovorEkipa(i)
            LOVAC_PUSHBACK -> odgovorPushback(i)
        }
    }

    fun preskoci() {
        if (faza != POJED || !cekaOdgovor) return
        poz.zaustaviGovor()
        val now = sat.sada()
        if (now >= pojedKraj) { cekaOdgovor = false; zavrsiPojed(); return }
        cekaOdgovor = false
        pit?.let { poz.oznaciOpcije(it, -1, -1, -1) }
        poz.status("⏭ Preskočeno", false)
        prelazDo = now + 350
    }

    fun ponudaIzbor(k: Int) {
        if (faza != PONUDA || !ponudaCeka || k !in 0..2) return
        ponudaCeka = false
        izbor = k
        ulog = when (k) { 0 -> ponudaNiza; 1 -> ponudaSrednja; else -> ponudaVisa }
        prednost = PREDNOST[k]
        poz.ponudaOdabrana(k, ulog, prednost)
        prelazDo = sat.sada() + 1200
    }

    // ---------------- 1) pojedinačna igra ----------------
    private fun sljedecePojedPitanje() {
        faza = POJED
        pit = bazen.sljedece()
        if (pit == null) { zavrsiPojed(); return }
        cekaOdgovor = true; prelazDo = 0
        poz.prikaziPitanje(pit!!, "✅ $pojedTocnih točnih  ·  💰 " + novac(pojedTocnih * POENI))
    }

    private fun odgovorPojed(i: Int) {
        if (!cekaOdgovor) return
        poz.zaustaviGovor()
        val now = sat.sada()
        if (now >= pojedKraj) { cekaOdgovor = false; zavrsiPojed(); return }
        cekaOdgovor = false
        val p = pit ?: return
        val tocno = (i == p.a)
        if (tocno) pojedTocnih++
        poz.oznaciOpcije(p, i, p.a, -1)
        poz.status(if (tocno) "✅ Točno! +500 €" else ("❌ Netočno — točno je: " + p.opts[p.a]), tocno)
        prelazDo = now + if (tocno) 600 else 1000
    }

    private fun zavrsiPojed() {
        if (faza != POJED) return
        poz.zaustaviGovor()
        poz.timer(0, false)
        faza = PONUDA
        ponudaCeka = true; prelazDo = 0; izbor = -1
        val c = pojedTocnih
        val zarada = c * POENI
        var niza = (c / 2) * POENI
        if (c > 0 && niza >= zarada) niza = maxOf(0, zarada - POENI)
        var visa = Math.ceil(c * 1.6).toInt() * POENI
        if (visa <= zarada) visa = zarada + POENI
        ponudaZarada = zarada; ponudaNiza = niza; ponudaSrednja = zarada; ponudaVisa = visa; ponudaTocnih = c
        poz.ponuda(zarada, niza, zarada, visa, c)
        poz.govori("Ponuda lovca. Niža ponuda $niza eura, osvojeni iznos $zarada eura, viša ponuda $visa eura.")
    }

    // ---------------- 3) ploča potjere ----------------
    private fun pocniPlocu() {
        plIgPoz = prednost; plLovPoz = 0; plRunda = 0; plocaProsao = false
        sljedecaPlocaRunda()
    }

    private fun sljedecaPlocaRunda() {
        faza = PLOCA_PITANJA
        plRunda++
        pit = bazen.sljedece()
        val p = pit
        if (p == null) { prikaziKraj(false, 0, "Nema više pitanja."); return }
        val now = sat.sada()
        igOdg = NEMA; lovOdg = NEMA; prvi = null; prelazDo = 0
        plocaDeadline = now + SEK_PLOCA_PRVI
        val od = TEZ_OD[tezina]
        aiVrijeme = now + od[0] + (rnd.nextDouble() * (od[1] - od[0])).toLong()
        aiOpcija = if (rnd.nextInt(100) < TEZ_PROC[tezina]) p.a else drugiOdgovor(p.a)
        poz.timer(0, false)
        poz.ploca(plIgPoz, plLovPoz)
        poz.prikaziPitanje(p, "Ti: $plIgPoz  ·  Lovac: $plLovPoz  ·  Izlaz: $CILJ")
        poz.status("Ti i Lovac odgovarate na isto pitanje — tko prvi odgovori, drugi ima 5 s.", false)
    }

    private fun odgovorPloca(i: Int) {
        if (igOdg != NEMA) return
        val now = sat.sada()
        if (now >= plocaDeadline) return
        poz.zaustaviGovor()
        igOdg = i
        poz.oznaciOdabrano(i)
        if (prvi == null) {
            prvi = "igrac"
            plocaDeadline = now + SEK_PLOCA_5
            poz.timer(plocaDeadline, true)
            poz.status("⚡ Odgovorio/la si prvi/a — Lovac ima 5 s…", true)
        }
        if (lovOdg != NEMA) zavrsiPlocaRundu(now)
    }

    private fun zavrsiPlocaRundu(now: Long) {
        val p = pit ?: return
        poz.zaustaviGovor()
        faza = PLOCA_REVEAL
        poz.timer(0, false)
        val igT = (igOdg == p.a)
        val lovT = (lovOdg == p.a)
        if (igT) plIgPoz++
        if (lovT) plLovPoz++
        poz.oznaciOpcije(p, igOdg, p.a, lovOdg)
        poz.ploca(plIgPoz, plLovPoz)
        poz.status(
            "Točan odgovor: ${L[p.a]}. ${p.opts[p.a]}\nTi: ${opis(igOdg, igT)}  ·  Lovac: ${opis(lovOdg, lovT)}",
            igT
        )
        poz.govori("Točan odgovor je ${p.opts[p.a]}.")
        prelazDo = now + SEK_REVEAL
    }

    private fun opis(odg: Int, tocno: Boolean): String {
        if (odg <= -1) return "⌛ nije odgovorio/la"
        return if (tocno) "✅ točno (+1)" else "❌ netočno"
    }

    // ---------------- 4a) završna potjera — ekipa (ti) ----------------
    private fun pocniEkipu() {
        faza = EKIPA
        ekipaTocnih = 0; ekipaCeka = false; prelazDo = 0
        ekipaKraj = sat.sada() + sekFinale()
        poz.timer(ekipaKraj, false)
        sljedeceEkipaPitanje()
    }

    private fun sljedeceEkipaPitanje() {
        pit = bazen.sljedece()
        val p = pit
        if (p == null) { zavrsiEkipu(); return }
        ekipaCeka = true; prelazDo = 0
        poz.prikaziPitanje(p, "✅ $ekipaTocnih točnih  ·  Koraci: ${1 + ekipaTocnih}")
    }

    private fun odgovorEkipa(i: Int) {
        if (!ekipaCeka) return
        poz.zaustaviGovor()
        val now = sat.sada()
        if (now >= ekipaKraj) { ekipaCeka = false; zavrsiEkipu(); return }
        ekipaCeka = false
        val p = pit ?: return
        val tocno = (i == p.a)
        if (tocno) ekipaTocnih++
        poz.oznaciOpcije(p, i, p.a, -1)
        poz.status(if (tocno) "✅ Točno!" else ("❌ Netočno — točno je: " + p.opts[p.a]), tocno)
        prelazDo = now + if (tocno) 450 else 800
    }

    private fun zavrsiEkipu() {
        if (faza != EKIPA) return
        poz.zaustaviGovor()
        koraci = 1 + ekipaTocnih
        faza = EKIPA_ISHOD
        prelazDo = sat.sada() + SEK_UVOD_LOVCA
        poz.timer(0, false)
        poz.status("Ekipa je skupila $koraci koraka. Kreće Lovac!", true)
        poz.govori("Tvoji koraci: $koraci. Kreće lovac!")
    }

    // ---------------- 4b) završna potjera — Lovac ----------------
    private fun zapocniLovca() {
        finLovPoz = 0
        val now = sat.sada()
        lovKraj = now + sekFinale()
        poz.lovac(0, koraci)
        poz.timer(lovKraj, false)
        sljedecaRundaFinala()
    }

    private fun sljedecaRundaFinala() {
        faza = LOVAC_PITANJE
        pit = bazen.sljedece()
        val p = pit
        if (p == null) { zavrsiLovca(); return }
        val now = sat.sada()
        val od = FIN_OD[tezina]
        aiVrijemeLovac = now + od[0] + (rnd.nextDouble() * (od[1] - od[0])).toLong()
        aiOpcijaLovac = if (rnd.nextInt(100) < FIN_PROC[tezina]) p.a else drugiOdgovor(p.a)
        pushbackAktivna = false
        poz.timer(lovKraj, false)
        poz.lovac(finLovPoz, koraci)
        poz.prikaziPitanje(p, "LOVAC $finLovPoz / $koraci  ·  tvoji koraci: $koraci")
        poz.opcijeZakljucaj()
        poz.status("😈 Lovac razmišlja…", false)
    }

    private fun lovacOdgovara(now: Long) {
        val p = pit ?: return
        poz.zaustaviGovor()
        if (aiOpcijaLovac == p.a) {
            finLovPoz++
            faza = LOVAC_REVEAL
            prelazDo = now + SEK_REVEAL_LOVAC
            poz.oznaciOpcije(p, -1, p.a, aiOpcijaLovac)
            poz.lovac(finLovPoz, koraci)
            poz.status("✅ Lovac je točno odgovorio (+1)  →  LOVAC $finLovPoz / $koraci", false)
        } else {
            faza = LOVAC_PUSHBACK
            pushbackAktivna = true
            pushStart = now
            pushKraj = now + SEK_PUSHBACK
            poz.opcijeZaPushback(p, aiOpcijaLovac)
            poz.status("❌ Lovac je promašio!  ⏱ IMAŠ 5 SEKUNDI — odgovori na isto pitanje!", true)
            poz.timer(pushKraj, true)
            poz.govori("Lovac je promašio. Pet sekundi!")
        }
    }

    private fun odgovorPushback(i: Int) {
        if (faza != LOVAC_PUSHBACK) return
        poz.zaustaviGovor()
        val now = sat.sada()
        pushbackAktivna = false
        lovKraj += (now - pushStart)
        val p = pit ?: return
        val tocno = (i >= 0 && i == p.a)
        if (tocno) finLovPoz = maxOf(0, finLovPoz - 1)
        faza = LOVAC_REVEAL
        prelazDo = now + SEK_REVEAL_PUSH
        poz.oznaciOpcije(p, if (i >= 0) i else -1, p.a, aiOpcijaLovac)
        poz.lovac(finLovPoz, koraci)
        when {
            i < 0 -> poz.status("⌛ Nisi odgovorio/la u 5 s — Lovac ostaje na $finLovPoz / $koraci. Točno: ${p.opts[p.a]}", false)
            tocno -> {
                poz.status("✅ Točno! Lovcu −1 korak  →  LOVAC $finLovPoz / $koraci", true)
                poz.govori("Točno! Lovcu se oduzima korak.")
            }
            else -> poz.status("❌ Netočno — Lovac ostaje na $finLovPoz / $koraci. Točno: ${p.opts[p.a]}", false)
        }
        poz.timer(lovKraj, false)
    }

    private fun zavrsiLovca() {
        if (faza == KRAJ) return
        if (finLovPoz >= koraci) prikaziKraj(false, 0, "Lovac je stigao tvojih $koraci koraka u završnoj potjeri.")
        else prikaziKraj(true, ulog, "Lovac nije uspio stići tvojih $koraci koraka — pobijedio/la si Lovca!")
    }

    // ---------------- kraj ----------------
    private fun prikaziKraj(pobjeda: Boolean, iznos: Int, pod: String) {
        faza = KRAJ
        radi = false
        poz.timer(0, false)
        var stat = "Pojedinačno: $pojedTocnih točnih (" + novac(pojedTocnih * POENI) + ")"
        stat += "  ·  Ponuda: " + (if (izbor >= 0) IZBOR_NAZIV[izbor] else "-") + " (" + novac(ulog) + ", $prednost koraka)"
        stat += "  ·  Ploča: " + (if (plocaProsao) "prošao/la" else "uhvaćen/a") + " ($plIgPoz : $plLovPoz)"
        if (plocaProsao) stat += "  ·  Finale: $koraci koraka, Lovac $finLovPoz"
        poz.gotovo(pobjeda, iznos, pod, stat)
        poz.govori(if (pobjeda) "Pobjeda! Osvojio si $iznos eura!" else "Lovac je pobijedio. Više sreće drugi put!")
    }
}
