package hr.potjera.compose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * 3D studio "Potjera" u OpenGL ES 2.0 (bez vanjskih biblioteka):
 *  - pod i pozornica, veliki ekran s teksturom (POTJERA logo, faza, iznos),
 *  - voditelj (lik u odijelu za govornicom, animirana gesta rukom),
 *  - ploča potjere 0..7 (🙂 zelena kugla = ti, 😈 crvena kugla = Lovac),
 *  - ljestvica završne potjere (narančasto = Lovac prošao, zlatno = Lovac, plavo = cilj).
 */

object Nacin3D {
    const val EKRAN = 0     // samo voditelj + veliki ekran (pojedinačno, ponuda)
    const val PLOCA = 1     // ploča potjere 0..7
    const val LJESTVICA = 2 // završna potjera: ljestvica 0..koraci
    const val DVODOJ = 3    // dvoboj: ploča 0..7 s 2–4 tokena igrača (bez Lovca)
}

data class Stanje3D(
    val nacin: Int = Nacin3D.EKRAN,
    val naslov: String = "1. POJEDINAČNA IGRA",
    val iznos: String = "0 €",
    val pod: String = "",
    val igPoz: Int = 0,
    val lovPoz: Int = 0,
    val lovacPoz: Int = 0,
    val koraci: Int = 1,
    val centrirano: Boolean = false,  // scena točno u sredini kadra (npr. 3D panel na početnom ekranu u landscapeu)
    val pozicije: List<Int> = emptyList(), // Nacin3D.DVODOJ: polja (0..ciljPloca) svih igrača po redu (2–4 tokena)
    val ciljPloca: Int = 7,              // Nacin3D.DVODOJ: broj polja na ploči (7 = klasična ploča 0..7; 30 = dvoboj na 30 pitanja)
    val blize: Boolean = false           // centrirano: kamera bliže (veća ploča) kad je studio u lijevom dijelu ekrana
)

/** Compose komponenta: GLSurfaceView s 3D studijom. */
@Composable
fun Studio3D(stanje: Stanje3D, modifier: Modifier = Modifier) {
    val vlasnik = LocalLifecycleOwner.current
    val pogled = remember { arrayOfNulls<Studio3DView>(1) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            Studio3DView(ctx).also {
                it.postaviStanje(stanje)
                pogled[0] = it
            }
        },
        update = { v -> v.postaviStanje(stanje) }
    )
    DisposableEffect(vlasnik) {
        val obs = LifecycleEventObserver { _, ev ->
            when (ev) {
                Lifecycle.Event.ON_RESUME -> pogled[0]?.onResume()
                Lifecycle.Event.ON_PAUSE -> pogled[0]?.onPause()
                else -> {}
            }
        }
        vlasnik.lifecycle.addObserver(obs)
        try { pogled[0]?.onResume() } catch (_: Exception) { }
        onDispose {
            vlasnik.lifecycle.removeObserver(obs)
            try { pogled[0]?.onPause() } catch (_: Exception) { }
        }
    }
}

class Studio3DView(ctx: Context) : GLSurfaceView(ctx) {
    private val renderer = Studio3DRenderer()

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        preserveEGLContextOnPause = true
        isFocusable = false
        isFocusableInTouchMode = false
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun postaviStanje(s: Stanje3D) { renderer.postaviStanje(s) }
}

class Studio3DRenderer : GLSurfaceView.Renderer {

    private val zakljucavanje = Any()
    private val bitmap = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
    @Volatile private var stanje = Stanje3D()
    @Volatile private var verzija = 0        // povećava glavni thread kad se bitmap promijeni (pod lockom)
    @Volatile private var uploadVerzija = -1 // verzija koja je zadnja učitana u GL teksturu (GL thread)
    @Volatile private var spremno = false

    // programi i lokacije
    private var programBoja = 0
    private var programTeksture = 0
    private var uMvp = 0
    private var uNorm = 0
    private var uBoja = 0
    private var aPoz = 0
    private var aNorm = 0
    private var tMvp = 0
    private var tPoz = 0
    private var tUv = 0
    private var tTex = 0

    // mreže (VBO)
    private var vboKocka = 0
    private var brojKocka = 0
    private var vboKugla = 0
    private var brojKugla = 0
    private var vboPod = 0
    private var vboEkran = 0
    private var tekstura = 0
    private var proj = Mat4.identitet()
    @Volatile private var omjer = 1.78f
    @Volatile private var portret = false

    init {
        synchronized(zakljucavanje) {
            nacrtajEkran(bitmap, stanje)
            verzija++
        }
    }

    fun postaviStanje(s: Stanje3D) {
        if (s == stanje) return
        stanje = s
        synchronized(zakljucavanje) {
            nacrtajEkran(bitmap, s)
            verzija++
        }
    }

    // ============================================================
    //  OpenGL lifecycle
    // ============================================================
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.015f, 0.025f, 0.07f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        programBoja = program(VRH_BOJA, FRAG_BOJA)
        uMvp = GLES20.glGetUniformLocation(programBoja, "uMVP")
        uNorm = GLES20.glGetUniformLocation(programBoja, "uNormMat")
        uBoja = GLES20.glGetUniformLocation(programBoja, "uBoja")
        aPoz = GLES20.glGetAttribLocation(programBoja, "aPoz")
        aNorm = GLES20.glGetAttribLocation(programBoja, "aNorm")

        programTeksture = program(VRH_TEX, FRAG_TEX)
        tMvp = GLES20.glGetUniformLocation(programTeksture, "uMVP")
        tPoz = GLES20.glGetAttribLocation(programTeksture, "aPoz")
        tUv = GLES20.glGetAttribLocation(programTeksture, "aUv")
        tTex = GLES20.glGetUniformLocation(programTeksture, "uTex")

        val kocka = geometrijaKocke()
        vboKocka = vbo(kocka); brojKocka = kocka.size / 6
        val kugla = geometrijaKugle(10, 14)
        vboKugla = vbo(kugla); brojKugla = kugla.size / 6
        vboPod = vbo(geometrijaPoda())
        vboEkran = vbo(geometrijaEkrana())

        val id = IntArray(1)
        GLES20.glGenTextures(1, id, 0)
        tekstura = id[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tekstura)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        synchronized(zakljucavanje) {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            uploadVerzija = verzija
        }
        spremno = true
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val a = width.toFloat() / height.coerceAtLeast(1).toFloat()
        omjer = a
        portret = a < 1f
        // Portret (telefon uspravno): širi okomiti FOV da cijela pozornica stane u širinu;
        // landscape (TV / telefon vodoravno): malo širi FOV i scena podignuta iznad HUD-a.
        proj = Mat4.perspektiva(if (portret) 60f else 48f, a, 0.1f, 90f)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!spremno) return
        val s = stanje
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val t = (SystemClock.uptimeMillis() % 100000L) / 1000f
        // Kamera: blago njiše lijevo-desno i gore-dolje; prilagođena omjeru ekrana.
        val vp: FloatArray
        if (portret) {
            // Portret: kamera dalje da ploča (sužena na bx) i voditelj stanu u širinu ekrana.
            val a = omjer.coerceIn(0.32f, 0.98f)
            val d = (2.3f / (tan(Math.toRadians(30.0)).toFloat() * a)).coerceIn(8.0f, 15.5f)
            val eye = floatArrayOf(0.2f + sin(t * 0.25f) * 0.08f, 2.36f + sin(t * 0.4f) * 0.03f, 1.2f + d)
            val pogledM = Mat4.pogled(eye, floatArrayOf(0.2f, 1.8f, -0.4f), floatArrayOf(0f, 1f, 0f))
            // Scena je u gornjem dijelu ekrana (donji dio prekriva HUD s pitanjem i odgovorima).
            // Kod ploče i ljestvice scena je još malo više da se pločice i kugle vide iznad HUD-a.
            val pomak = if (s.centrirano) 0f else if (s.nacin == Nacin3D.EKRAN) 0.14f else 0.30f
            vp = Mat4.umnozi(Mat4.umnozi(Mat4.translacija(0f, pomak, 0f), proj), pogledM)
        } else if (s.centrirano) {
            // Landscape s HUD panelom desno: studio je lijevo u kadru, kamera dalje da stane cijela ploča.
            val a = omjer.coerceIn(1f, 3f)
            val d = if (s.blize) (4.4f / (tan(Math.toRadians(24.0)).toFloat() * a)).coerceIn(5.5f, 10f)
            else (6.33f / (tan(Math.toRadians(24.0)).toFloat() * a)).coerceIn(6.0f, 12f)
            val eye = floatArrayOf(0.25f + sin(t * 0.25f) * 0.12f, 2.35f + sin(t * 0.4f) * 0.03f, 1.2f + d)
            val pogledM = Mat4.pogled(eye, floatArrayOf(0.25f, 1.95f, -0.4f), floatArrayOf(0f, 1f, 0f))
            // blize: studio ispunjava vlastiti lijevi okvir pa scena ostaje centrirana (bez pomaka ulijevo)
            val pomakX = if (s.blize) 0f else -0.30f
            vp = Mat4.umnozi(Mat4.umnozi(Mat4.translacija(pomakX, 0f, 0f), proj), pogledM)
        } else {
            val eye = floatArrayOf(0.25f + sin(t * 0.25f) * 0.16f, 2.35f + sin(t * 0.4f) * 0.04f, 6.9f)
            val pogledM = Mat4.pogled(eye, floatArrayOf(0.25f, 1.95f, -0.4f), floatArrayOf(0f, 1f, 0f))
            vp = Mat4.umnozi(Mat4.umnozi(Mat4.translacija(0f, 0.45f, 0f), proj), pogledM)
        }

        GLES20.glUseProgram(programBoja)

        // Pod studija (velik da pokrije cijeli kadar i u portretu s udaljenom kamerom)
        crtaj(vp, vboPod, 6, Mat4.umnozi(Mat4.translacija(0f, 0f, -1f), Mat4.skala(40f, 1f, 40f)), 0.035f, 0.06f, 0.18f)
        // Pozornica (blago uzdignuta ploha)
        crtaj(vp, vboPod, 6, Mat4.umnozi(Mat4.translacija(0.3f, 0.006f, -0.2f), Mat4.skala(7.4f, 1f, 3.9f)), 0.055f, 0.095f, 0.3f)
        // Stražnji zid
        crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(0.6f, 3.4f, -4.05f), Mat4.skala(32f, 14f, 0.2f)), 0.025f, 0.035f, 0.11f)
        // Okvir velikog ekrana
        crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(0.75f, 2.55f, -3.66f), Mat4.skala(5.32f, 2.82f, 0.1f)), 0.1f, 0.24f, 0.68f)

        // Govornica (u portretu bliže sredini da stane u uži kadar)
        val hx = if (portret) -2.0f else -2.5f
        crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(hx, 0.4f, -1f), Mat4.skala(1.15f, 0.8f, 0.42f)), 0.05f, 0.08f, 0.27f)
        crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(hx, 0.83f, -1f), Mat4.skala(1.22f, 0.06f, 0.5f)), 0.88f, 0.64f, 0.18f)

        // Voditelj
        crtajVoditelja(vp, t)

        // Ploča / ljestvica
        when (s.nacin) {
            Nacin3D.PLOCA -> crtajPlocu(vp, s, t)
            Nacin3D.LJESTVICA -> crtajLjestvicu(vp, s, t)
            Nacin3D.DVODOJ -> crtajDvobojPlocu(vp, s, t)
        }

        // Veliki ekran (tekstura)
        GLES20.glUseProgram(programTeksture)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tekstura)
        GLES20.glUniform1i(tTex, 0)
        if (uploadVerzija != verzija) {
            synchronized(zakljucavanje) {
                if (uploadVerzija != verzija) {
                    GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap)
                    uploadVerzija = verzija
                }
            }
        }
        val mvpE = Mat4.umnozi(vp, Mat4.umnozi(Mat4.translacija(0.75f, 2.55f, -3.6f), Mat4.skala(5f, 2.5f, 1f)))
        GLES20.glUniformMatrix4fv(tMvp, 1, false, mvpE, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboEkran)
        GLES20.glEnableVertexAttribArray(tPoz)
        GLES20.glVertexAttribPointer(tPoz, 3, GLES20.GL_FLOAT, false, 20, 0)
        GLES20.glEnableVertexAttribArray(tUv)
        GLES20.glVertexAttribPointer(tUv, 2, GLES20.GL_FLOAT, false, 20, 12)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    // ============================================================
    //  Scena: voditelj, ploča, ljestvica
    // ============================================================
    private fun crtajVoditelja(vp: FloatArray, t: Float) {
        val bob = sin(t * 1.5f) * 0.018f
        val sway = sin(t * 0.6f) * 6f
        val hx = if (portret) -2.0f else -2.5f
        val h = Mat4.umnozi(Mat4.translacija(hx, bob, -1.6f), Mat4.rotY(sway))
        val odijeloR = 0.07f; val odijeloG = 0.11f; val odijeloB = 0.27f
        val kozaR = 0.9f; val kozaG = 0.71f; val kozaB = 0.56f

        fun dio(lokalni: FloatArray, r: Float, g: Float, b: Float) =
            crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(h, lokalni), r, g, b)

        fun kugla(lokalni: FloatArray, r: Float, g: Float, b: Float) =
            crtaj(vp, vboKugla, brojKugla, Mat4.umnozi(h, lokalni), r, g, b)

        // cipele i noge
        for (x in floatArrayOf(-0.13f, 0.13f)) {
            dio(Mat4.umnozi(Mat4.translacija(x, 0.045f, 0.05f), Mat4.skala(0.22f, 0.09f, 0.36f)), 0.03f, 0.03f, 0.05f)
            dio(Mat4.umnozi(Mat4.translacija(x, 0.48f, 0f), Mat4.skala(0.2f, 0.82f, 0.24f)), 0.055f, 0.065f, 0.12f)
        }
        // torzo (sako)
        dio(Mat4.umnozi(Mat4.translacija(0f, 1.2f, 0f), Mat4.skala(0.62f, 0.62f, 0.32f)), odijeloR, odijeloG, odijeloB)
        // košulja i kravata
        dio(Mat4.umnozi(Mat4.translacija(0f, 1.24f, 0.165f), Mat4.skala(0.18f, 0.44f, 0.03f)), 0.88f, 0.9f, 0.95f)
        dio(Mat4.umnozi(Mat4.translacija(0f, 1.21f, 0.188f), Mat4.skala(0.065f, 0.36f, 0.02f)), 0.78f, 0.1f, 0.13f)
        // vrat, glava, kosa
        dio(Mat4.umnozi(Mat4.translacija(0f, 1.555f, 0f), Mat4.skala(0.16f, 0.13f, 0.16f)), 0.86f, 0.66f, 0.5f)
        kugla(Mat4.umnozi(Mat4.translacija(0f, 1.75f, 0.015f), Mat4.skala(0.185f, 0.185f, 0.185f)), kozaR, kozaG, kozaB)
        kugla(Mat4.umnozi(Mat4.translacija(0f, 1.8f, -0.04f), Mat4.skala(0.195f, 0.195f, 0.195f)), 0.12f, 0.085f, 0.07f)
        // oči (dvije male tamne kuglice na prednjoj strani glave)
        kugla(Mat4.umnozi(Mat4.translacija(-0.065f, 1.775f, 0.175f), Mat4.skala(0.028f, 0.028f, 0.02f)), 0.08f, 0.06f, 0.05f)
        kugla(Mat4.umnozi(Mat4.translacija(0.065f, 1.775f, 0.175f), Mat4.skala(0.028f, 0.028f, 0.02f)), 0.08f, 0.06f, 0.05f)

        // lijeva ruka (opuštena, blago njiše)
        val angL = -8f + sin(t * 1.1f) * 3f
        val rukaL = Mat4.umnozi(Mat4.translacija(-0.37f, 1.47f, 0f), Mat4.rotZ(angL))
        dio(Mat4.umnozi(rukaL, Mat4.umnozi(Mat4.translacija(0f, -0.3f, 0f), Mat4.skala(0.14f, 0.6f, 0.16f))), odijeloR, odijeloG, odijeloB)
        dio(Mat4.umnozi(rukaL, Mat4.umnozi(Mat4.translacija(0f, -0.63f, 0f), Mat4.skala(0.11f, 0.13f, 0.12f))), kozaR, kozaG, kozaB)

        // desna ruka (gestikulira prema ploči)
        val angR = 26f + sin(t * 1.8f) * 12f
        val rukaR = Mat4.umnozi(Mat4.translacija(0.37f, 1.47f, 0f), Mat4.rotZ(angR))
        dio(Mat4.umnozi(rukaR, Mat4.umnozi(Mat4.translacija(0f, -0.3f, 0f), Mat4.skala(0.14f, 0.6f, 0.16f))), odijeloR, odijeloG, odijeloB)
        dio(Mat4.umnozi(rukaR, Mat4.umnozi(Mat4.translacija(0f, -0.63f, 0f), Mat4.skala(0.11f, 0.13f, 0.12f))), kozaR, kozaG, kozaB)
    }

    private fun crtajPlocu(vp: FloatArray, s: Stanje3D, t: Float) {
        val n = 8
        val bx = if (portret) 0.55f else 1f   // u portretu sužena ploča da stane u uži kadar
        val sirina = 0.72f * bx
        val razmak = 0.16f * bx
        val ukupno = n * sirina + (n - 1) * razmak
        val x0 = 0.3f - ukupno / 2f + sirina / 2f
        val bob = sin(t * 2.4f) * 0.06f
        for (i in 0 until n) {
            val x = x0 + i * (sirina + razmak)
            val izlaz = i == 7
            val ig = i == s.igPoz
            val lov = i == s.lovPoz
            // Animacija ploče: svjetlosni val putuje duž pločice, a polja na kojima su tokeni jače pulsiraju.
            val val_ = 0.76f + 0.24f * sin(t * 2.8f - i * 0.75f)
            val puls = 0.84f + 0.16f * sin(t * 3.8f)
            // baza pločice (blago diše s valom)
            crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(x, 0.04f + 0.02f * sin(t * 2.8f - i * 0.75f), 1.2f), Mat4.skala(sirina + 0.06f * bx, 0.08f, 0.72f)), 0.02f, 0.04f, 0.14f + 0.10f * val_)
            val boja = when {
                ig && lov -> floatArrayOf(0.98f * puls, 0.74f * puls, 0.18f * puls)
                ig -> floatArrayOf(1.0f * puls, 0.56f * puls, 0.12f * puls)
                lov -> floatArrayOf(0.82f * puls, 0.16f * puls, 0.2f * puls)
                izlaz -> floatArrayOf(0.16f * val_, 0.46f * val_, 1.0f)
                else -> floatArrayOf(0.08f * val_, 0.25f * val_, 0.85f * val_)
            }
            crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(x, 0.18f + 0.02f * sin(t * 2.8f - i * 0.75f), 1.2f), Mat4.skala(sirina, 0.2f, 0.66f)), boja[0].coerceAtMost(1f), boja[1].coerceAtMost(1f), boja[2].coerceAtMost(1f))
            // kugle: zelena = igrač, crvena = Lovac (ako su na istom polju, razdvojene); poskoče i pulsiraju
            val pomak = if (ig && lov) 0.17f * bx else 0f
            val rK = 0.17f * (if (bx < 1f) 0.8f else 1f) * (1f + 0.07f * sin(t * 3.4f))
            if (ig) crtaj(vp, vboKugla, brojKugla, Mat4.umnozi(Mat4.translacija(x - pomak, 0.58f + bob, 1.2f), Mat4.skala(rK, rK, rK)), 0.2f, 0.95f, 0.5f)
            if (lov) crtaj(vp, vboKugla, brojKugla, Mat4.umnozi(Mat4.translacija(x + pomak, 0.58f - bob, 1.2f), Mat4.skala(rK * 1.06f, rK * 1.06f, rK * 1.06f)), 1.0f, 0.22f, 0.2f)
        }
    }

    /**
     * Ploča za dvoboj: 2–4 tokena igrača u različitim bojama (zeleni, crveni, žuti, ljubičasti).
     * Broj pločica = ciljPloca + 1 (0..30 za dvoboj na 30 pitanja).
     * Animacija: svjetlosni val putuje pločom, zauzete pločice pulsiraju u boji igrača, tokeni poskakuju.
     */
    private fun crtajDvobojPlocu(vp: FloatArray, s: Stanje3D, t: Float) {
        val cilj = s.ciljPloca.coerceIn(1, 40)
        val n = cilj + 1
        val bx = if (portret) 0.55f else 1f
        val ukupno = 6.9f * bx
        val razmak = ukupno / (n * 14.5f)
        val sirina = (ukupno - (n - 1) * razmak) / n
        val x0 = 0.3f - ukupno / 2f + sirina / 2f
        val bob = sin(t * 2.5f) * 0.06f
        val poz = s.pozicije.map { it.coerceIn(0, cilj) }
        val boje = arrayOf(
            floatArrayOf(0.2f, 0.95f, 0.5f),
            floatArrayOf(1.0f, 0.25f, 0.2f),
            floatArrayOf(1.0f, 0.85f, 0.2f),
            floatArrayOf(0.7f, 0.42f, 1.0f)
        )
        for (i in 0 until n) {
            val x = x0 + i * (sirina + razmak)
            val izlaz = i == cilj
            val ovdje = ArrayList<Int>()
            for (k in poz.indices) if (poz[k] == i) ovdje.add(k)
            val val_ = 0.76f + 0.24f * sin(t * 2.8f - i * 0.55f)
            val puls = 0.84f + 0.16f * sin(t * 3.8f)
            val dizanje = 0.02f * sin(t * 2.8f - i * 0.55f)
            // baza pločice
            crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(x, 0.04f + dizanje, 1.2f), Mat4.skala(sirina + 0.025f * bx, 0.08f, 0.72f)), 0.02f, 0.04f, 0.14f + 0.10f * val_)
            val boja = when {
                ovdje.size >= 2 -> floatArrayOf(0.98f * puls, 0.74f * puls, 0.18f * puls)
                ovdje.size == 1 -> {
                    val c = boje[ovdje[0] % 4]
                    floatArrayOf(c[0] * puls, c[1] * puls, c[2] * puls)
                }
                izlaz -> floatArrayOf(0.16f * val_, 0.46f * val_, 1.0f)
                else -> floatArrayOf(0.08f * val_, 0.25f * val_, 0.85f * val_)
            }
            crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(x, 0.18f + dizanje, 1.2f), Mat4.skala(sirina, 0.2f, 0.66f)), boja[0].coerceAtMost(1f), boja[1].coerceAtMost(1f), boja[2].coerceAtMost(1f))
            val k = ovdje.size
            if (k > 0) {
                val mjesto = sirina / k
                val r = if (n > 12) 0.115f * bx else minOf(0.16f * bx, mjesto * 0.46f)
                val korak = if (n > 12) 2.35f * r else mjesto
                val rPuls = r * (1f + 0.08f * sin(t * 3.6f))
                for ((j, ig) in ovdje.withIndex()) {
                    val off = (j - (k - 1) / 2f) * korak
                    val c = boje[ig % 4]
                    val skok = 0.58f + bob * (if (ig % 2 == 0) 1f else -1f)
                    crtaj(vp, vboKugla, brojKugla,
                        Mat4.umnozi(Mat4.translacija(x + off, skok, 1.2f), Mat4.skala(rPuls, rPuls, rPuls)),
                        c[0], c[1], c[2])
                }
            }
        }
    }

    private fun crtajLjestvicu(vp: FloatArray, s: Stanje3D, t: Float) {
        val cilj = s.koraci.coerceAtLeast(1)
        val n = (cilj + 1).coerceAtMost(48)
        val bx = if (portret) 0.55f else 1f
        val lijevo = 0.3f + (-2.85f - 0.3f) * bx
        val desno = 0.3f + (3.45f - 0.3f) * bx
        val ukupno = desno - lijevo
        val korak = ukupno / n
        val razmak = minOf(0.07f, korak * 0.16f)
        val sirina = korak - razmak
        val lp = s.lovacPoz.coerceIn(0, cilj).coerceAtMost(n - 1)
        val zadnji = n - 1
        val bob = sin(t * 2.2f) * 0.045f
        val isti = lp == zadnji
        for (i in 0 until n) {
            val x = lijevo + korak * i + korak / 2f
            crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(x, 0.04f, 1.2f), Mat4.skala(sirina + 0.03f, 0.08f, 0.68f)), 0.02f, 0.04f, 0.14f)
            val boja = when {
                i == lp -> floatArrayOf(1.0f, 0.8f, 0.2f)
                i == zadnji -> floatArrayOf(0.16f, 0.44f, 1.0f)
                i < lp -> floatArrayOf(1.0f, 0.5f, 0.1f)
                else -> floatArrayOf(0.07f, 0.2f, 0.62f)
            }
            crtaj(vp, vboKocka, brojKocka, Mat4.umnozi(Mat4.translacija(x, 0.18f, 1.2f), Mat4.skala(sirina, 0.2f, 0.62f)), boja[0], boja[1], boja[2])
            val pomak = if (isti) 0.12f else 0f
            if (i == lp) crtaj(vp, vboKugla, brojKugla, Mat4.umnozi(Mat4.translacija(x - pomak, 0.56f + bob, 1.2f), Mat4.skala(0.17f, 0.17f, 0.17f)), 1.0f, 0.22f, 0.2f)
            if (i == zadnji) crtaj(vp, vboKugla, brojKugla, Mat4.umnozi(Mat4.translacija(x + pomak, 0.56f - bob, 1.2f), Mat4.skala(0.17f, 0.17f, 0.17f)), 0.2f, 0.95f, 0.5f)
        }
    }

    // ============================================================
    //  Crtanje jednog mesh-a s uniform bojom
    // ============================================================
    private fun crtaj(vp: FloatArray, vboId: Int, brojVrhova: Int, model: FloatArray, r: Float, g: Float, b: Float) {
        val mvp = Mat4.umnozi(vp, model)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix3fv(uNorm, 1, false, Mat4.norm3(model), 0)
        GLES20.glUniform3f(uBoja, r, g, b)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(aPoz)
        GLES20.glVertexAttribPointer(aPoz, 3, GLES20.GL_FLOAT, false, 24, 0)
        GLES20.glEnableVertexAttribArray(aNorm)
        GLES20.glVertexAttribPointer(aNorm, 3, GLES20.GL_FLOAT, false, 24, 12)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, brojVrhova)
    }

    // ============================================================
    //  Tekstura velikog ekrana (Canvas crtanje)
    // ============================================================
    private fun nacrtajEkran(bmp: Bitmap, s: Stanje3D) {
        val c = Canvas(bmp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()

        val poz = Paint(Paint.ANTI_ALIAS_FLAG)
        poz.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(0xFF0B1D63.toInt(), 0xFF2255D8.toInt(), 0xFF0A1850.toInt()),
            null, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w, h, poz)

        // Svijetle linije pri vrhu (studijski reflektor)
        val linija = Paint().apply { color = 0x333F7BFF; strokeWidth = 4f }
        for (i in 0..5) c.drawLine(0f, 34f + i * 12f, w, 34f + i * 12f, linija)

        // Okvir
        val okvir = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 12f; color = 0xFF6FA0FF.toInt()
        }
        c.drawRoundRect(RectF(8f, 8f, w - 8f, h - 8f), 24f, 24f, okvir)

        // POTJERA neon logo
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF3B3B.toInt()
            textSize = 120f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
            setShadowLayer(26f, 0f, 0f, 0xCCFF2A2A.toInt())
        }
        c.drawText("POTJERA", w / 2f, 140f, tp)

        // Naziv faze
        val np = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBFD2FF.toInt()
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
        }
        c.drawText(s.naslov.uppercase(), w / 2f, 200f, np)

        // Veliki iznos
        val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 150f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(18f, 0f, 6f, 0x88000000.toInt())
        }
        // Smanji veliki iznos ako je tekst preširok (npr. „Osvojio/la si 2.500 €“).
        while (ip.textSize > 56f && ip.measureText(s.iznos) > w - 90f) ip.textSize -= 6f
        c.drawText(s.iznos, w / 2f, 362f, ip)

        // Podtekst (pozicija / koraci)
        if (s.pod.isNotEmpty()) {
            val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFE08A.toInt()
                textSize = 44f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            c.drawText(s.pod, w / 2f, 448f, pp)
        }
    }

    // ============================================================
    //  Geometrija i GL pomoćnici
    // ============================================================
    private fun vbo(podaci: FloatArray): Int {
        val b = ByteBuffer.allocateDirect(podaci.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        b.put(podaci); b.position(0)
        val id = IntArray(1)
        GLES20.glGenBuffers(1, id, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, podaci.size * 4, b, GLES20.GL_STATIC_DRAW)
        return id[0]
    }

    private fun kompajliraj(vrsta: Int, izvor: String): Int {
        val s = GLES20.glCreateShader(vrsta)
        GLES20.glShaderSource(s, izvor)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(s)
            GLES20.glDeleteShader(s)
            throw RuntimeException("GL shader: $log")
        }
        return s
    }

    private fun program(vrh: String, frag: String): Int {
        val p = GLES20.glCreateProgram()
        val v = kompajliraj(GLES20.GL_VERTEX_SHADER, vrh)
        val f = kompajliraj(GLES20.GL_FRAGMENT_SHADER, frag)
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("GL program: " + GLES20.glGetProgramInfoLog(p))
        return p
    }

    /** Jedinična kocka (stranica 1, centar u ishodištu): 36 vrhova × (položaj 3 + normala 3). */
    private fun geometrijaKocke(): FloatArray {
        val out = ArrayList<Float>(36 * 6)
        fun lice(nx: Float, ny: Float, nz: Float, v: Array<FloatArray>) {
            for (k in intArrayOf(0, 1, 2, 0, 2, 3)) {
                out.add(v[k][0]); out.add(v[k][1]); out.add(v[k][2])
                out.add(nx); out.add(ny); out.add(nz)
            }
        }
        val h = 0.5f
        lice(0f, 0f, 1f, arrayOf(floatArrayOf(-h, -h, h), floatArrayOf(h, -h, h), floatArrayOf(h, h, h), floatArrayOf(-h, h, h)))
        lice(0f, 0f, -1f, arrayOf(floatArrayOf(h, -h, -h), floatArrayOf(-h, -h, -h), floatArrayOf(-h, h, -h), floatArrayOf(h, h, -h)))
        lice(1f, 0f, 0f, arrayOf(floatArrayOf(h, -h, h), floatArrayOf(h, -h, -h), floatArrayOf(h, h, -h), floatArrayOf(h, h, h)))
        lice(-1f, 0f, 0f, arrayOf(floatArrayOf(-h, -h, -h), floatArrayOf(-h, -h, h), floatArrayOf(-h, h, h), floatArrayOf(-h, h, -h)))
        lice(0f, 1f, 0f, arrayOf(floatArrayOf(-h, h, h), floatArrayOf(h, h, h), floatArrayOf(h, h, -h), floatArrayOf(-h, h, -h)))
        lice(0f, -1f, 0f, arrayOf(floatArrayOf(-h, -h, -h), floatArrayOf(h, -h, -h), floatArrayOf(h, -h, h), floatArrayOf(-h, -h, h)))
        return out.toFloatArray()
    }

    /** Kugla polumjera 1 (skaliraj po polumjeru): vrhovi × (položaj 3 + normala 3). */
    private fun geometrijaKugle(prstenovi: Int, segmenti: Int): FloatArray {
        val out = ArrayList<Float>(prstenovi * segmenti * 6 * 6)
        fun tacka(i: Int, j: Int): FloatArray {
            val phi = Math.PI * i / prstenovi
            val theta = 2.0 * Math.PI * j / segmenti
            val x = (sin(phi) * cos(theta)).toFloat()
            val y = cos(phi).toFloat()
            val z = (sin(phi) * sin(theta)).toFloat()
            return floatArrayOf(x, y, z)
        }
        fun dodaj(a: FloatArray, b: FloatArray, c: FloatArray) {
            for (p in arrayOf(a, b, c)) {
                out.add(p[0]); out.add(p[1]); out.add(p[2])
                out.add(p[0]); out.add(p[1]); out.add(p[2])
            }
        }
        for (i in 0 until prstenovi) {
            for (j in 0 until segmenti) {
                val a = tacka(i, j); val b = tacka(i + 1, j); val c = tacka(i + 1, j + 1); val d = tacka(i, j + 1)
                if (i != 0) dodaj(a, b, d)
                if (i != prstenovi - 1) dodaj(b, c, d)
            }
        }
        return out.toFloatArray()
    }

    /** Jedinična ploha u ravnini XZ (y = 0), normala gore. */
    private fun geometrijaPoda(): FloatArray {
        val h = 0.5f
        val v = arrayOf(floatArrayOf(-h, 0f, h), floatArrayOf(h, 0f, h), floatArrayOf(h, 0f, -h), floatArrayOf(-h, 0f, -h))
        val out = ArrayList<Float>(36)
        for (k in intArrayOf(0, 1, 2, 0, 2, 3)) {
            out.add(v[k][0]); out.add(v[k][1]); out.add(v[k][2])
            out.add(0f); out.add(1f); out.add(0f)
        }
        return out.toFloatArray()
    }

    /** Quad ekrana u ravnini XY s UV koordinatama (TRIANGLE_STRIP): 4 vrha × (položaj 3 + uv 2). */
    private fun geometrijaEkrana(): FloatArray = floatArrayOf(
        -0.5f, -0.5f, 0f, 0f, 1f,
        0.5f, -0.5f, 0f, 1f, 1f,
        -0.5f, 0.5f, 0f, 0f, 0f,
        0.5f, 0.5f, 0f, 1f, 0f
    )

    companion object {
        private const val VRH_BOJA = """
uniform mat4 uMVP;
uniform mat3 uNormMat;
uniform vec3 uBoja;
attribute vec3 aPoz;
attribute vec3 aNorm;
varying vec3 vBoja;
void main() {
    vec3 n = normalize(uNormMat * aNorm);
    vec3 svjetlo = normalize(vec3(0.35, 0.85, 0.55));
    float d = max(dot(n, svjetlo), 0.0);
    vBoja = uBoja * (0.42 + d * 0.72);
    gl_Position = uMVP * vec4(aPoz, 1.0);
}
"""
        private const val FRAG_BOJA = """
precision mediump float;
varying vec3 vBoja;
void main() { gl_FragColor = vec4(vBoja, 1.0); }
"""
        private const val VRH_TEX = """
uniform mat4 uMVP;
attribute vec3 aPoz;
attribute vec2 aUv;
varying vec2 vUv;
void main() { vUv = aUv; gl_Position = uMVP * vec4(aPoz, 1.0); }
"""
        private const val FRAG_TEX = """
precision mediump float;
uniform sampler2D uTex;
varying vec2 vUv;
void main() { gl_FragColor = texture2D(uTex, vUv); }
"""
    }
}
