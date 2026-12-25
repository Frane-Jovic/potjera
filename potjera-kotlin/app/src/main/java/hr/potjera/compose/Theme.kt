package hr.potjera.compose

import android.content.Context
import android.content.res.Configuration
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Paleta showa "Potjera"
val Pozadina = Color(0xFF101522)
val Panel = Color(0xFF1B2435)
val Gumb = Color(0xFF26334A)
val Okvir = Color(0xFF465875)
val Zlato = Color(0xFFF2C14E)
val Zelena = Color(0xFF2CA66F)
val ZelenaT = Color(0xFF7DF0BD)
val Crvena = Color(0xFFE74C3C)
val CrvenaT = Color(0xFFFF8F8F)
val Prigusen = Color(0xFFAAB6CA)
val Tekst = Color(0xFFF4F6FB)
val Odabrano = Color(0xFF3D3316)
val OkPoz = Color(0xFF17452F)
val FailPoz = Color(0xFF4A1F22)
val ChasePoz = Color(0xFF3A2026)
val Tamno = Color(0xFF1A1A1A)

// Boje studija iz showa (plava pozornica + crveno svjetlo + narančasta ljestvica)
val PlavaT = Color(0xFF1E4FD8)
val PlavaS = Color(0xFF10235E)
val PlavaTamna = Color(0xFF0E1B4A)
val CrvenaNeon = Color(0xFFFF2D2D)
val Narancasta = Color(0xFFFF7A18)
val NarancastaT = Color(0xFFD83A10)
val StudioCrna = Color(0xFF070B18)
val PlavaSvijetla = Color(0xFFBFD2FF)

private val potjeraBoje = darkColorScheme(
    primary = Zlato,
    onPrimary = Tamno,
    secondary = Zlato,
    onSecondary = Tamno,
    background = Pozadina,
    onBackground = Tekst,
    surface = Panel,
    onSurface = Tekst,
    surfaceVariant = Gumb,
    onSurfaceVariant = Tekst,
    outline = Okvir,
    error = Crvena,
    onError = Tekst
)

@Composable
fun PotjeraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = potjeraBoje, content = content)
}

/** Studijska pozadina: crveno svjetlo lijevo, plava pozornica desno, tamno prema dolje. */
@Composable
fun StudioPozadina(modifier: Modifier = Modifier, sadrzaj: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(Color(0xFF3E0C13), Color(0xFF1B1440), Color(0xFF102A78), StudioCrna),
                start = Offset.Zero,
                end = Offset(1500f, 1300f)
            )
        ),
        content = sadrzaj
    )
}

/** Crveni neon logo POTJERA. */
@Composable
fun PotjeraLogo(f: Float = 1f, velicina: Float = 28f) {
    Text(
        text = "POTJERA",
        color = Color(0xFFFF3B3B),
        fontWeight = FontWeight.Black,
        fontSize = (velicina * f).sp,
        letterSpacing = (2.5f * f).sp,
        style = TextStyle(
            shadow = Shadow(color = Color(0xCCFF2A2A), offset = Offset(0f, 0f), blurRadius = 24f)
        )
    )
}

fun vrijemeTekst(sek: Long): String {
    val s = if (sek < 0) 0 else sek
    return "%d:%02d".format(s / 60, s % 60)
}

/** TV (Android TV / Google TV) ili TV-omjer ekrana (16:9, landscape ≥900×≤600 dp, npr. emulacija). */
fun jeTvUredjaj(context: Context): Boolean {
    return try {
        val c = context.resources.configuration
        val ui = c.uiMode and Configuration.UI_MODE_TYPE_MASK
        ui == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            (c.screenWidthDp >= 900 && c.screenHeightDp <= 600 && c.orientation == Configuration.ORIENTATION_LANDSCAPE)
    } catch (_: Exception) { false }
}
