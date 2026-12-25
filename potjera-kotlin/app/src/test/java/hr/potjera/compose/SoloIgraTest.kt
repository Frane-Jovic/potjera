package hr.potjera.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.PriorityQueue
import java.util.Random

/**
 * JVM test logike solo igre (Kotlin engine): virtualni sat + lažna pozornica + fiksni Random.
 * Port scenarija iz stare aplikacije (potjera/android/desktop/TestSolo.java):
 *  1) pobjeda, 2) uhvaćen na ploči 3:3, 3) poraz u finalu, 4) pushback, 5) preskakanje.
 */
class SoloIgraTest {

    private class Zadatak(val t: Long, val red: Long, val r: Runnable)

    private class VirtualniSat : SoloIgra.Sat {
        var sada = 1000L
        private var red = 0L
        private val pq = PriorityQueue<Zadatak>(11, Comparator { a, b ->
            if (a.t != b.t) a.t.compareTo(b.t) else a.red.compareTo(b.red)
        })

        override fun sada(): Long = sada

        override fun odgodi(r: Runnable, ms: Long) {
            pq.add(Zadatak(sada + maxOf(0L, ms), red++, r))
        }

        fun korak(): Boolean {
            val z = pq.poll() ?: return false
            if (z.t > sada) sada = z.t
            z.r.run()
            return true
        }
    }

    /** Random koji uvijek vraća istu vrijednost v (0.0 = AI uvijek točan i najbrži; 0.999 = uvijek netočan i najsporiji). */
    private class FiksniRandom(var v: Double) : Random() {
        override fun nextDouble(): Double = v
        override fun nextFloat(): Float = v.toFloat()
        override fun nextInt(bound: Int): Int {
            if (bound <= 1) return 0
            val x = Math.floor(v * bound).toInt()
            return x.coerceIn(0, bound - 1)
        }
        override fun nextInt(): Int = (v * 1000).toInt()
        override fun nextLong(): Long = (v * 1000).toLong()
        override fun nextBoolean(): Boolean = v < 0.5
        override fun nextBytes(bytes: ByteArray) {
            for (i in bytes.indices) bytes[i] = (v * 255).toInt().toByte()
        }
    }

    private class FakePoz : SoloIgra.Pozornica {
        var pit: Pit? = null
        var pod = ""
        var status = ""
        var dobro = false
        var opcijeUkljucene = false
        var gotovo = false
        var pobjeda = false
        var iznos = 0
        var podKraj = ""
        var stat = ""
        var igPoz = -1
        var lovPoz = -1
        var koraci = -1
        var ponudaVidljiva = false
        var pZarada = 0
        var pNiza = 0
        var pSrednja = 0
        var pVisa = 0
        var pushbacka = 0
        var govora = 0
        var preskoka = 0
        var pitanja = 0

        override fun prikaziPitanje(pit: Pit, pod: String) {
            this.pit = pit; this.pod = pod; opcijeUkljucene = true; ponudaVidljiva = false; pitanja++
        }
        override fun oznaciOdabrano(i: Int) { opcijeUkljucene = false }
        override fun oznaciOpcije(pit: Pit, igOdg: Int, tocan: Int, lovOdg: Int) { opcijeUkljucene = false }
        override fun opcijeZaPushback(pit: Pit, lovOdg: Int) { opcijeUkljucene = true; pushbacka++ }
        override fun opcijeZakljucaj() { opcijeUkljucene = false }
        override fun status(tekst: String, dobro: Boolean) {
            status = tekst; this.dobro = dobro
            if (tekst.startsWith("⏭")) preskoka++
        }
        override fun timer(krajMs: Long, sakrijNaNulu: Boolean) { }
        override fun ploca(igPoz: Int, lovPoz: Int) { this.igPoz = igPoz; this.lovPoz = lovPoz }
        override fun lovac(lovPoz: Int, koraci: Int) { this.lovPoz = lovPoz; this.koraci = koraci }
        override fun ponuda(zarada: Int, niza: Int, srednja: Int, visa: Int, tocnih: Int) {
            ponudaVidljiva = true; opcijeUkljucene = false
            pZarada = zarada; pNiza = niza; pSrednja = srednja; pVisa = visa
        }
        override fun ponudaOdabrana(izbor: Int, ulog: Int, prednost: Int) { ponudaVidljiva = false }
        override fun gotovo(pobjeda: Boolean, iznos: Int, pod: String, statistika: String) {
            gotovo = true; this.pobjeda = pobjeda; this.iznos = iznos; podKraj = pod; stat = statistika
        }
        override fun govori(tekst: String) { govora++ }
        override fun zaustaviGovor() { }
    }

    private fun vozi(scen: String, igra: SoloIgra, sat: VirtualniSat, poz: FakePoz, rnd: FiksniRandom) {
        val kraj = sat.sada() + 400000L
        var preskociOstalo = if (scen == "preskakanje") 2 else 0
        while (!poz.gotovo && sat.sada() < kraj) {
            val f = igra.faza
            if (scen == "finalniPoraz" && f == SoloIgra.EKIPA && rnd.v > 0.5) rnd.v = 0.0
            if (scen == "pushback" && f == SoloIgra.LOVAC_REVEAL && poz.pushbacka >= 1 && rnd.v > 0.5) rnd.v = 0.0
            if (f == SoloIgra.PONUDA && poz.ponudaVidljiva) {
                igra.ponudaIzbor(if (scen == "finalniPoraz" || scen == "pushback") 2 else 1)
            } else if (poz.opcijeUkljucene) {
                val pit = igra.pit
                var tocno = true
                if (f == SoloIgra.POJED) {
                    if (preskociOstalo > 0) {
                        preskociOstalo--
                        igra.preskoci()
                        if (!sat.korak()) break
                        continue
                    }
                    tocno = true
                } else if (f == SoloIgra.PLOCA_PITANJA) {
                    tocno = scen != "uhvacen"
                } else if (f == SoloIgra.EKIPA) {
                    tocno = !(scen == "finalniPoraz" || scen == "pushback" || scen == "preskakanje")
                } else if (f == SoloIgra.LOVAC_PUSHBACK) {
                    tocno = true
                }
                val i = if (tocno) pit!!.a else (pit!!.a + 1) % 3
                igra.odgovor(i)
            }
            if (!sat.korak()) break
        }
    }

    private fun novaIgra(rnd: FiksniRandom, sat: VirtualniSat, poz: FakePoz): SoloIgra {
        val igra = SoloIgra(Pitanja.Bazen(sva, rnd), sat, poz, rnd)
        igra.postaviTezinu(1)
        igra.postaviTempo(true)
        igra.pokreni()
        return igra
    }

    @Test
    fun bazen() {
        val rnd = FiksniRandom(0.37)
        val bz = Pitanja.Bazen(sva, rnd)
        repeat(300) {
            val q = bz.sljedece()
            assertTrue("loše pitanje", q != null && q.opts.size == 3 && q.a in 0..2)
            assertTrue(
                "duple opcije",
                q!!.opts[0] != q.opts[1] && q.opts[1] != q.opts[2] && q.opts[0] != q.opts[2]
            )
        }
    }

    @Test
    fun pobjeda() {
        val rnd = FiksniRandom(0.999)
        val sat = VirtualniSat()
        val poz = FakePoz()
        val igra = novaIgra(rnd, sat, poz)
        vozi("pobjeda", igra, sat, poz, rnd)
        assertTrue("trebao je biti kraj s pobjedom: ${poz.podKraj}", poz.gotovo && poz.pobjeda)
        assertEquals(igra.ulog, poz.iznos)
        assertTrue(igra.ulog > 0)
        assertEquals(1, igra.izbor)
        assertEquals(igra.pojedTocnih * 500, igra.ulog)
        assertTrue(igra.plocaProsao)
        assertEquals(7, igra.plIgPoz)
        assertEquals(0, igra.plLovPoz)
        assertEquals(1 + igra.ekipaTocnih, igra.koraci)
        assertTrue(igra.koraci > 1)
        assertTrue(igra.finLovPoz < igra.koraci)
        assertTrue(poz.stat.contains("Finale:"))
        assertTrue(poz.govora > 5)
        println("SCENARIJ 1 (pobjeda) OK | pojed=${igra.pojedTocnih} ulog=${igra.ulog} koraci=${igra.koraci} lovac=${igra.finLovPoz} | ${poz.stat}")
    }

    @Test
    fun uhvacenNaPloci() {
        val rnd = FiksniRandom(0.0)
        val sat = VirtualniSat()
        val poz = FakePoz()
        val igra = novaIgra(rnd, sat, poz)
        vozi("uhvacen", igra, sat, poz, rnd)
        assertTrue("trebao je biti poraz na ploči", poz.gotovo && !poz.pobjeda && poz.iznos == 0)
        assertFalse(igra.plocaProsao)
        assertEquals(3, igra.plIgPoz)
        assertEquals(3, igra.plLovPoz)
        assertTrue(poz.podKraj.contains("ploči"))
        assertEquals(0, igra.koraci)
        println("SCENARIJ 2 (uhvaćen na ploči) OK | ploca=${igra.plIgPoz}:${igra.plLovPoz} | ${poz.podKraj}")
    }

    @Test
    fun porazUFinalu() {
        val rnd = FiksniRandom(0.999)
        val sat = VirtualniSat()
        val poz = FakePoz()
        val igra = novaIgra(rnd, sat, poz)
        vozi("finalniPoraz", igra, sat, poz, rnd)
        assertTrue("trebao je biti poraz u finalu", poz.gotovo && !poz.pobjeda && poz.iznos == 0)
        assertTrue(igra.plocaProsao)
        assertEquals(2, igra.izbor)
        assertTrue(igra.ulog > igra.pojedTocnih * 500)
        assertEquals(0, igra.ekipaTocnih)
        assertEquals(1, igra.koraci)
        assertTrue(igra.finLovPoz >= 1)
        assertTrue(poz.podKraj.contains("završnoj potjeri"))
        println("SCENARIJ 3 (poraz u finalu) OK | ulog=${igra.ulog} koraci=${igra.koraci} lovac=${igra.finLovPoz} | ${poz.podKraj}")
    }

    @Test
    fun pushback() {
        val rnd = FiksniRandom(0.999)
        val sat = VirtualniSat()
        val poz = FakePoz()
        val igra = novaIgra(rnd, sat, poz)
        vozi("pushback", igra, sat, poz, rnd)
        assertTrue("kraj", poz.gotovo && !poz.pobjeda)
        assertEquals(1, poz.pushbacka)
        assertEquals(1, igra.koraci)
        assertEquals(1, igra.finLovPoz)
        println("SCENARIJ 4 (pushback) OK | pushbacka=${poz.pushbacka} koraci=${igra.koraci} lovac=${igra.finLovPoz}")
    }

    @Test
    fun preskakanje() {
        val rnd = FiksniRandom(0.999)
        val sat = VirtualniSat()
        val poz = FakePoz()
        val igra = novaIgra(rnd, sat, poz)
        vozi("preskakanje", igra, sat, poz, rnd)
        assertEquals(2, poz.preskoka)
        assertTrue("igra završena", poz.gotovo)
        assertTrue(igra.pojedTocnih > 0 && igra.izbor == 1)
        println("SCENARIJ 5 (preskakanje) OK | preskoka=${poz.preskoka} pojed=${igra.pojedTocnih} pitanja=${poz.pitanja}")
    }

    companion object {
        private fun nadjiJson(): File {
            val kandidati = listOf(
                File("src/main/assets/kviz_podaci.json"),
                File("app/src/main/assets/kviz_podaci.json"),
                File("../app/src/main/assets/kviz_podaci.json")
            )
            return kandidati.firstOrNull { it.exists() }
                ?: error("kviz_podaci.json nije nađen: " + kandidati.joinToString { it.absolutePath })
        }

        private val sva: List<Pitanje> by lazy {
            val json = String(nadjiJson().readBytes(), StandardCharsets.UTF_8)
            val lista = Pitanja.ucitaj(json)
            assertTrue("premalo pitanja: ${lista.size}", lista.size > 7000)
            lista
        }
    }
}
