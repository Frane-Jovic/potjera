package hr.potjera.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testovi 3D matematike (Mat4) za studio. */
class Mat4Test {

    private fun jedake(a: FloatArray, b: FloatArray) {
        assertEquals(a.size, b.size)
        for (i in a.indices) assertEquals("indeks $i", a[i], b[i], 1e-5f)
    }

    @Test
    fun identitet() {
        val a = Mat4.umnozi(Mat4.identitet(), Mat4.translacija(1f, 2f, 3f))
        jedake(a, Mat4.translacija(1f, 2f, 3f))
        jedake(Mat4.umnozi(Mat4.skala(2f, 3f, 4f), Mat4.identitet()), Mat4.skala(2f, 3f, 4f))
    }

    @Test
    fun translacijaTocke() {
        val m = Mat4.translacija(1f, 2f, 3f)
        // točka (1, 1, 1) + (1, 2, 3) = (2, 3, 4)
        assertEquals(2f, m[0] * 1f + m[4] * 1f + m[8] * 1f + m[12], 1e-5f)
        assertEquals(3f, m[1] * 1f + m[5] * 1f + m[9] * 1f + m[13], 1e-5f)
        assertEquals(4f, m[2] * 1f + m[6] * 1f + m[10] * 1f + m[14], 1e-5f)
    }

    @Test
    fun rotacijaY90() {
        val m = Mat4.rotY(90f)
        // točka (1, 0, 0) -> (0, 0, -1)
        assertEquals(0f, m[0] * 1f, 1e-5f)
        assertEquals(0f, m[1] * 1f, 1e-5f)
        assertEquals(-1f, m[2] * 1f, 1e-5f)
    }

    @Test
    fun rotacijaZ90() {
        val m = Mat4.rotZ(90f)
        // točka (1, 0, 0) -> (0, 1, 0)
        assertEquals(0f, m[0] * 1f, 1e-5f)
        assertEquals(1f, m[1] * 1f, 1e-5f)
    }

    @Test
    fun perspektivaIPogled() {
        val p = Mat4.perspektiva(60f, 16f / 9f, 0.1f, 100f)
        assertEquals(-1f, p[11], 1e-6f)
        assertTrue(p[0] > 0f && p[5] > 0f)
        val v = Mat4.pogled(floatArrayOf(0f, 0f, 5f), floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 1f, 0f))
        // kamera u (0,0,5) gleda prema -Z: ishodište je na z_view = -5
        val z = v[2] * 0f + v[6] * 0f + v[10] * 0f + v[14]
        assertEquals(-5f, z, 1e-4f)
    }

    @Test
    fun norm3IzdvajaGornjiLijeviDio() {
        val n = Mat4.norm3(Mat4.rotX(90f))
        assertEquals(9, n.size)
        assertEquals(1f, n[0], 1e-5f)
        assertEquals(0f, n[4], 1e-5f)
        assertEquals(1f, n[5], 1e-5f)
    }
}
