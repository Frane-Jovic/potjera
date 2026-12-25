package hr.potjera.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max

/**
 * Minimalni QR Code generator (Model 2, byte mode, ECC level L, verzije 1–4 → do 78 bajtova).
 * Bez vanjskih biblioteka — dovoljno za URL adresu TV domaćina (npr. „http://192.168.1.128:8100").
 * Implementacija prati standardni Reed–Solomon / mask postupak (Nayuki QR generator).
 */
object Qr {
    // ECC L, verzije 1..4: kapacitet podataka (bajtovi), broj podatkovnih i EC kodnih riječi (1 blok).
    private val KAPACITET = intArrayOf(17, 32, 53, 78)
    private val PODATKOVNE_RIJECI = intArrayOf(19, 34, 55, 80)
    private val EC_RIJECI = intArrayOf(7, 10, 15, 20)

    private const val KAZNA_N1 = 3
    private const val KAZNA_N2 = 3
    private const val KAZNA_N3 = 40
    private const val KAZNA_N4 = 10

    /** Vraća matricu modula (true = crno, indeks [red][stupac]), bez tihe zone; null ako tekst ne stane. */
    fun generiraj(tekst: String): Array<BooleanArray>? {
        val bajtovi = tekst.toByteArray(Charsets.UTF_8)
        var idx = -1
        for (v in 0..3) {
            if (bajtovi.size <= KAPACITET[v]) { idx = v; break }
        }
        if (idx < 0) return null
        val verzija = idx + 1
        val n = 17 + 4 * verzija

        val data = kodirajPodatke(bajtovi, PODATKOVNE_RIJECI[idx])
        val ec = rsOstatak(data, rsGenerator(EC_RIJECI[idx]))
        val svi = data + ec

        val osnova = Array(n) { BooleanArray(n) }
        val funk = Array(n) { BooleanArray(n) }
        crtajFunkcije(osnova, funk, verzija)

        var najbolja: Array<BooleanArray>? = null
        var najboljiSkor = Int.MAX_VALUE
        for (maska in 0..7) {
            val m = Array(n) { osnova[it].clone() }
            postaviFormat(m, maska)
            postaviPodatke(m, funk, svi)
            primijeniMasku(m, funk, maska)
            val skor = kazna(m)
            if (skor < najboljiSkor) {
                najboljiSkor = skor
                najbolja = m
            }
        }
        return najbolja
    }

    // ------------------------------------------------------------
    //  Podaci + Reed–Solomon
    // ------------------------------------------------------------
    private fun kodirajPodatke(bajtovi: ByteArray, dataRijeci: Int): IntArray {
        val bitovi = ArrayList<Int>(dataRijeci * 8)
        fun dodaj(vrijednost: Int, duljina: Int) {
            for (i in duljina - 1 downTo 0) bitovi.add((vrijednost ushr i) and 1)
        }
        dodaj(0b0100, 4)                 // byte mode
        dodaj(bajtovi.size, 8)           // broj bajtova (verzije 1–9)
        for (b in bajtovi) dodaj(b.toInt() and 0xFF, 8)
        val kapBitova = dataRijeci * 8
        var terminator = 0
        while (bitovi.size < kapBitova && terminator < 4) { bitovi.add(0); terminator++ }
        while (bitovi.size % 8 != 0) bitovi.add(0)
        val out = IntArray(dataRijeci)
        val puniBajtovi = bitovi.size / 8
        for (i in 0 until dataRijeci) {
            if (i < puniBajtovi) {
                var v = 0
                for (k in 0 until 8) v = (v shl 1) or bitovi[i * 8 + k]
                out[i] = v
            } else {
                out[i] = if ((i - puniBajtovi) % 2 == 0) 0xEC else 0x11
            }
        }
        return out
    }

    private fun gfMnozi(a: Int, b: Int): Int {
        var x = a
        var y = b
        var r = 0
        while (y != 0) {
            if ((y and 1) != 0) r = r xor x
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11D
            y = y ushr 1
        }
        return r
    }

    private fun rsGenerator(stupanj: Int): IntArray {
        val g = IntArray(stupanj)
        g[stupanj - 1] = 1
        var korijen = 1
        for (i in 0 until stupanj) {
            for (j in 0 until stupanj) {
                g[j] = gfMnozi(g[j], korijen)
                if (j + 1 < stupanj) g[j] = g[j] xor g[j + 1]
            }
            korijen = gfMnozi(korijen, 2)
        }
        return g
    }

    private fun rsOstatak(data: IntArray, gen: IntArray): IntArray {
        val rem = IntArray(gen.size)
        for (b in data) {
            val faktor = (b xor rem[0]) and 0xFF
            for (i in 0 until rem.size - 1) rem[i] = rem[i + 1]
            rem[rem.size - 1] = 0
            for (i in gen.indices) rem[i] = rem[i] xor gfMnozi(gen[i], faktor)
        }
        return rem
    }

    // ------------------------------------------------------------
    //  Funkcijski uzorci
    // ------------------------------------------------------------
    private fun crtajFunkcije(m: Array<BooleanArray>, funk: Array<BooleanArray>, verzija: Int) {
        val n = m.size
        // vremenski uzorak (redak i stupac 6)
        for (i in 0 until n) {
            m[6][i] = i % 2 == 0; funk[6][i] = true
            m[i][6] = i % 2 == 0; funk[i][6] = true
        }
        // pronalazni uzorci (3 kuta)
        crtajPronalaznik(m, funk, 3, 3)
        crtajPronalaznik(m, funk, n - 4, 3)
        crtajPronalaznik(m, funk, 3, n - 4)
        // poravnavajući uzorak (verzije 2–4 imaju točno jedan, dolje desno)
        if (verzija >= 2) {
            val p = n - 7
            for (dy in -2..2) for (dx in -2..2) {
                val crno = max(abs(dx), abs(dy)) != 1
                m[p + dy][p + dx] = crno
                funk[p + dy][p + dx] = true
            }
        }
        // rezerviraj mjesta za format (bitovi se upisuju po maski) + tamni modul
        oznaciFormat(funk)
        postaviFormat(m, 0)
    }

    private fun crtajPronalaznik(m: Array<BooleanArray>, funk: Array<BooleanArray>, cx: Int, cy: Int) {
        val n = m.size
        for (dy in -4..4) for (dx in -4..4) {
            val x = cx + dx
            val y = cy + dy
            if (x in 0 until n && y in 0 until n) {
                val dist = max(abs(dx), abs(dy))
                m[y][x] = dist != 2 && dist != 4
                funk[y][x] = true
            }
        }
    }

    private fun oznaciFormat(funk: Array<BooleanArray>) {
        val n = funk.size
        for (i in 0..5) funk[i][8] = true
        funk[7][8] = true
        funk[8][8] = true
        funk[8][7] = true
        for (i in 9..14) funk[8][14 - i] = true
        for (i in 0..7) funk[8][n - 1 - i] = true
        for (i in 8..14) funk[n - 15 + i][8] = true
        funk[n - 8][8] = true
    }

    private fun postaviFormat(m: Array<BooleanArray>, maska: Int) {
        val n = m.size
        val data = (0b01 shl 3) or maska   // ECC L = 01
        var rem = data
        for (i in 0 until 10) rem = (rem shl 1) xor (((rem ushr 9) and 1) * 0x537)
        val bits = ((data shl 10) or rem) xor 0x5412
        fun bit(i: Int): Boolean = ((bits ushr i) and 1) != 0
        // prva kopija (oko gornjeg lijevog pronalaznika)
        for (i in 0..5) m[i][8] = bit(i)
        m[7][8] = bit(6)
        m[8][8] = bit(7)
        m[8][7] = bit(8)
        for (i in 9..14) m[8][14 - i] = bit(i)
        // druga kopija
        for (i in 0..7) m[8][n - 1 - i] = bit(i)
        for (i in 8..14) m[n - 15 + i][8] = bit(i)
        m[n - 8][8] = true
    }

    // ------------------------------------------------------------
    //  Podaci u matricu + maskiranje
    // ------------------------------------------------------------
    private fun postaviPodatke(m: Array<BooleanArray>, funk: Array<BooleanArray>, kodneRijeci: IntArray) {
        val n = m.size
        var bit = 0
        val ukupno = kodneRijeci.size * 8
        var desno = n - 1
        while (desno >= 1) {
            if (desno == 6) desno = 5
            for (vert in 0 until n) {
                for (j in 0..1) {
                    val x = desno - j
                    val premaGore = ((desno + 1) and 2) == 0
                    val y = if (premaGore) n - 1 - vert else vert
                    if (!funk[y][x] && bit < ukupno) {
                        val b = (kodneRijeci[bit ushr 3] ushr (7 - (bit and 7))) and 1
                        m[y][x] = b != 0
                        bit++
                    }
                }
            }
            desno -= 2
        }
    }

    private fun uvjetMaske(maska: Int, x: Int, y: Int): Boolean = when (maska) {
        0 -> (x + y) % 2 == 0
        1 -> y % 2 == 0
        2 -> x % 3 == 0
        3 -> (x + y) % 3 == 0
        4 -> (x / 3 + y / 2) % 2 == 0
        5 -> (x * y) % 2 + (x * y) % 3 == 0
        6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
        else -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
    }

    private fun primijeniMasku(m: Array<BooleanArray>, funk: Array<BooleanArray>, maska: Int) {
        for (y in m.indices) for (x in m.indices) {
            if (!funk[y][x] && uvjetMaske(maska, x, y)) m[y][x] = !m[y][x]
        }
    }

    // ------------------------------------------------------------
    //  Kazna (odabir najbolje maske)
    // ------------------------------------------------------------
    private fun kazna(m: Array<BooleanArray>): Int {
        val n = m.size
        var rez = 0
        // susjedni moduli iste boje u recima + uzorci nalik pronalazniku
        for (y in 0 until n) {
            var boja = false
            var duljina = 0
            val povijest = IntArray(7)
            for (x in 0 until n) {
                if (m[y][x] == boja) {
                    duljina++
                    if (duljina == 5) rez += KAZNA_N1
                    else if (duljina > 5) rez++
                } else {
                    dodajPovijest(duljina, povijest, n)
                    if (!boja) rez += brojUzoraka(povijest) * KAZNA_N3
                    boja = m[y][x]
                    duljina = 1
                }
            }
            rez += zavrsiPovijest(boja, duljina, povijest, n) * KAZNA_N3
        }
        // isto po stupcima
        for (x in 0 until n) {
            var boja = false
            var duljina = 0
            val povijest = IntArray(7)
            for (y in 0 until n) {
                if (m[y][x] == boja) {
                    duljina++
                    if (duljina == 5) rez += KAZNA_N1
                    else if (duljina > 5) rez++
                } else {
                    dodajPovijest(duljina, povijest, n)
                    if (!boja) rez += brojUzoraka(povijest) * KAZNA_N3
                    boja = m[y][x]
                    duljina = 1
                }
            }
            rez += zavrsiPovijest(boja, duljina, povijest, n) * KAZNA_N3
        }
        // blokovi 2x2 iste boje
        for (y in 0 until n - 1) for (x in 0 until n - 1) {
            val c = m[y][x]
            if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) rez += KAZNA_N2
        }
        // ravnoteža tamnih i svijetlih modula
        var tamnih = 0
        for (y in 0 until n) for (x in 0 until n) if (m[y][x]) tamnih++
        val ukupno = n * n
        val k = (abs(tamnih * 20 - ukupno * 10) + ukupno - 1) / ukupno - 1
        rez += k * KAZNA_N4
        return rez
    }

    private fun dodajPovijest(duljina: Int, povijest: IntArray, n: Int) {
        var d = duljina
        if (povijest[0] == 0) d += n
        for (i in povijest.size - 1 downTo 1) povijest[i] = povijest[i - 1]
        povijest[0] = d
    }

    private fun brojUzoraka(povijest: IntArray): Int {
        val n = povijest[1]
        val jezgra = n > 0 && povijest[2] == n && povijest[3] == n * 3 && povijest[4] == n && povijest[5] == n
        var r = 0
        if (jezgra && povijest[0] >= n * 4 && povijest[6] >= n) r++
        if (jezgra && povijest[6] >= n * 4 && povijest[0] >= n) r++
        return r
    }

    private fun zavrsiPovijest(boja: Boolean, duljina: Int, povijest: IntArray, n: Int): Int {
        var d = duljina
        if (boja) {
            dodajPovijest(d, povijest, n)
            d = 0
        }
        d += n
        dodajPovijest(d, povijest, n)
        return brojUzoraka(povijest)
    }
}

/** QR kod kao Compose element: bijela kartica s tihom zonom i crnim modulima. */
@Composable
fun QrKod(tekst: String, velicina: Dp, modifier: Modifier = Modifier) {
    val matrica = remember(tekst) { Qr.generiraj(tekst) }
    val oblik = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(velicina)
            .clip(oblik)
            .background(Color.White)
            .padding(velicina * 0.11f),
        contentAlignment = Alignment.Center
    ) {
        if (matrica == null) {
            Text("QR nije moguć", color = Color.Black, fontSize = 11.sp, textAlign = TextAlign.Center)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val n = matrica.size
                val mod = minOf(size.width, size.height) / n
                val pomakX = (size.width - mod * n) / 2f
                val pomakY = (size.height - mod * n) / 2f
                for (y in 0 until n) {
                    for (x in 0 until n) {
                        if (matrica[y][x]) {
                            drawRect(
                                color = Color.Black,
                                topLeft = Offset(pomakX + x * mod, pomakY + y * mod),
                                size = Size(mod + 0.5f, mod + 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}
