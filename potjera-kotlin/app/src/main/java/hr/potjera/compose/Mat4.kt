package hr.potjera.compose

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Minimalna 4x4 matrica (column-major, kao OpenGL) za 3D studio — bez vanjskih biblioteka.
 * Sve funkcije vraćaju novi FloatArray(16).
 */
object Mat4 {

    fun identitet(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )

    fun translacija(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        x, y, z, 1f
    )

    fun skala(x: Float, y: Float, z: Float): FloatArray = floatArrayOf(
        x, 0f, 0f, 0f,
        0f, y, 0f, 0f,
        0f, 0f, z, 0f,
        0f, 0f, 0f, 1f
    )

    fun rotX(stupnjevi: Float): FloatArray {
        val r = Math.toRadians(stupnjevi.toDouble()).toFloat()
        val c = cos(r); val s = sin(r)
        return floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, c, s, 0f,
            0f, -s, c, 0f,
            0f, 0f, 0f, 1f
        )
    }

    fun rotY(stupnjevi: Float): FloatArray {
        val r = Math.toRadians(stupnjevi.toDouble()).toFloat()
        val c = cos(r); val s = sin(r)
        return floatArrayOf(
            c, 0f, -s, 0f,
            0f, 1f, 0f, 0f,
            s, 0f, c, 0f,
            0f, 0f, 0f, 1f
        )
    }

    fun rotZ(stupnjevi: Float): FloatArray {
        val r = Math.toRadians(stupnjevi.toDouble()).toFloat()
        val c = cos(r); val s = sin(r)
        return floatArrayOf(
            c, s, 0f, 0f,
            -s, c, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
    }

    /** Množenje matrica: a * b (primijeni b pa a). */
    fun umnozi(a: FloatArray, b: FloatArray): FloatArray {
        val r = FloatArray(16)
        for (c in 0..3) {
            for (row in 0..3) {
                var s = 0f
                for (k in 0..3) s += a[k * 4 + row] * b[c * 4 + k]
                r[c * 4 + row] = s
            }
        }
        return r
    }

    /** Perspektivna projekcija (fovY u stupnjevima). */
    fun perspektiva(fovY: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / tan(Math.toRadians(fovY / 2.0)).toFloat()
        val r = FloatArray(16)
        r[0] = f / aspect
        r[5] = f
        r[10] = (far + near) / (near - far)
        r[11] = -1f
        r[14] = 2f * far * near / (near - far)
        return r
    }

    /** Pogled iz [eye] prema [center] s vektorom gore [up]. */
    fun pogled(eye: FloatArray, center: FloatArray, up: FloatArray): FloatArray {
        val fx = center[0] - eye[0]; val fy = center[1] - eye[1]; val fz = center[2] - eye[2]
        val fl = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6f)
        val f = floatArrayOf(fx / fl, fy / fl, fz / fl)
        var sx = f[1] * up[2] - f[2] * up[1]
        var sy = f[2] * up[0] - f[0] * up[2]
        var sz = f[0] * up[1] - f[1] * up[0]
        val sl = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6f)
        sx /= sl; sy /= sl; sz /= sl
        val ux = sy * f[2] - sz * f[1]
        val uy = sz * f[0] - sx * f[2]
        val uz = sx * f[1] - sy * f[0]
        return floatArrayOf(
            sx, ux, -f[0], 0f,
            sy, uy, -f[1], 0f,
            sz, uz, -f[2], 0f,
            -(sx * eye[0] + sy * eye[1] + sz * eye[2]),
            -(ux * eye[0] + uy * eye[1] + uz * eye[2]),
            (f[0] * eye[0] + f[1] * eye[1] + f[2] * eye[2]),
            1f
        )
    }

    /** Gornji lijevi 3x3 dio matrice (3x3 column-major) za transformaciju normala. */
    fun norm3(m: FloatArray): FloatArray = floatArrayOf(
        m[0], m[1], m[2],
        m[4], m[5], m[6],
        m[8], m[9], m[10]
    )
}
