package hr.potjera.compose

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Provjera QR generatora prema referentnim matricama iz Python `qrcode` biblioteke
 * (Model 2, byte mode, ECC L, bez tihe zone). Generator sam odabire masku po kazni,
 * pa je referentna matrica uzeta za masku koju generator odabere (konkretno maska 2 za prvi URL;
 * svaka maska je standardno važeći QR, a dekoderi je čitaju jednako).
 */
class QrTest {

    private fun ocekivano(redovi: Array<String>): Array<BooleanArray> =
        Array(redovi.size) { y -> BooleanArray(redovi[y].length) { x -> redovi[y][x] == '1' } }

    @Test
    fun urlTvHost_192_168_1_128() {
        val m = Qr.generiraj("http://192.168.1.128:8100")
        assertNotNull(m)
        assertEquals(25, m!!.size) // verzija 2
        val ocek = ocekivano(arrayOf(
            "1111111000101010001111111",
            "1000001010100001001000001",
            "1011101000001010101011101",
            "1011101011101100001011101",
            "1011101001000010001011101",
            "1000001011011101101000001",
            "1111111010101010101111111",
            "0000000001110001000000000",
            "1111101111010101110101010",
            "1111110110101110010000010",
            "1010001000100001001101011",
            "1110100100001000100010001",
            "1001111101101100001110111",
            "1100100111000110000001010",
            "1011111010111101010101011",
            "1000000001010001000001001",
            "1000101010111100111110100",
            "0000000011101110100011100",
            "1111111011101000101011111",
            "1000001001101001100011011",
            "1011101011100101111111100",
            "1011101011111011101110111",
            "1011101011001000010000101",
            "1000001010001010101111001",
            "1111111010000101011111111"
        ))
        for (y in ocek.indices) assertArrayEquals("red $y", ocek[y], m[y])
    }

    @Test
    fun urlKratki() {
        val m = Qr.generiraj("http://10.0.0.5:8100")
        assertNotNull(m)
        assertEquals(25, m!!.size)
        val ocek = ocekivano(arrayOf(
            "1111111011000010001111111",
            "1000001000000010001000001",
            "1011101010011110101011101",
            "1011101011010100101011101",
            "1011101011110001001011101",
            "1000001001001100101000001",
            "1111111010101010101111111",
            "0000000001010011000000000",
            "1111001010000001010011101",
            "1100010111000010000000010",
            "0001101110000010101010000",
            "1100010010011100001101100",
            "0011101001010001101110111",
            "0000100111110111001010001",
            "0101111010101010100000110",
            "1011110001001100101001001",
            "0001111110010001111111111",
            "0000000010101100100010001",
            "1111111001111000101011111",
            "1000001000001000100010010",
            "1011101000011100111110010",
            "1011101011101111001110111",
            "1011101010011100011011110",
            "1000001010100001011010100",
            "1111111011101011000111111"
        ))
        for (y in ocek.indices) assertArrayEquals("red $y", ocek[y], m[y])
    }

    @Test
    fun verzijeIPronalaznici() {
        // kratki tekst -> verzija 1 (21x21), dulji -> verzija 3/4
        val v1 = Qr.generiraj("POTJERA")!!
        assertEquals(21, v1.size)
        val v3 = Qr.generiraj("http://192.168.100.200:8109/dvoboj")!!
        assert(v3.size == 29 || v3.size == 33)
        // pronalazni uzorak u kutu: 7x7 crni obrub, bijeli prsten, crno središte 3x3
        for (m in listOf(v1, v3)) {
            for (i in 0..6) {
                assert(m[0][i]); assert(m[6][i]); assert(m[i][0]); assert(m[i][6])
            }
            assert(!m[1][1]); assert(m[2][2]); assert(m[3][3])
            // tamni modul
            assert(m[m.size - 8][8])
        }
    }

    @Test
    fun neStaneUNajvećuVerziju() {
        assertNull(Qr.generiraj("x".repeat(79)))
        assertNotNull(Qr.generiraj("x".repeat(78)))
    }
}
