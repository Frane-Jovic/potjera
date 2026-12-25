package hr.potjera.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================
//  Studijski elementi po uzoru na TV show "Potjera":
//   - TimerKutija  (kutija s brojačem "0:32" iznad ljestvice)
//   - IznosPloca   (plavi panel s imenom i velikim iznosom, npr. "380.000 kn")
//   - Ljestvica    (narančasto-plava traka s brojem Lovca i ciljem)
//   - PlocaPotjere (ploča 0..7 s igračem i Lovcem)
// ============================================================

/** Kutija s timerom kao u showu (npr. "0:32"). */
@Composable
fun TimerKutija(tekst: String, boja: Color, f: Float, modifier: Modifier = Modifier) {
    val oblik = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .clip(oblik)
            .background(Color(0xFF0A1438))
            .border(1.5.dp, Color(0xFF7FA8FF), oblik)
            .padding(horizontal = (11 * f).dp, vertical = (3 * f).dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tekst,
            color = boja,
            fontWeight = FontWeight.Bold,
            fontSize = (20 * f).sp,
            letterSpacing = (1.2f * f).sp
        )
    }
}

/** Plavi panel s oznakom igrača i velikim iznosom (kao ploča "380.000 kn" u studiju). */
@Composable
fun IznosPloca(
    oznaka: String,
    iznos: String,
    podtekst: String,
    f: Float,
    modifier: Modifier = Modifier,
    bojaIznosa: Color = Tekst
) {
    val oblik = RoundedCornerShape((14 * f).dp)
    Column(
        modifier = modifier
            .clip(oblik)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF2452C8), Color(0xFF12318C), Color(0xFF0A1E5E))
                )
            )
            .border(2.dp, Color(0xFF4C7BE8), oblik)
            .padding(horizontal = (16 * f).dp, vertical = (9 * f).dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFDCE8FF))
                    .padding(horizontal = (7 * f).dp, vertical = (1 * f).dp)
            ) {
                Text(
                    oznaka,
                    color = Color(0xFF0A1A4A),
                    fontWeight = FontWeight.Black,
                    fontSize = (11 * f).sp,
                    letterSpacing = (1 * f).sp
                )
            }
            if (podtekst.isNotEmpty()) {
                Spacer(Modifier.width((8 * f).dp))
                Text(podtekst, color = Color(0xFFBFD2FF), fontWeight = FontWeight.Bold, fontSize = (12.5f * f).sp)
            }
        }
        Spacer(Modifier.height((1 * f).dp))
        Text(
            iznos,
            color = bojaIznosa,
            fontWeight = FontWeight.Black,
            fontSize = (30 * f).sp,
            letterSpacing = (0.5f * f).sp
        )
    }
}

/**
 * Ljestvica potjere (kao u showu): traka s poljima 0..koraci.
 * Narančasta polja = Lovac je prošao, zlatno polje = trenutni položaj Lovca (broj),
 * plava polja = ono što Lovcu preostaje, svijetlo plavo polje = cilj (tvoji koraci).
 */
@Composable
fun Ljestvica(lovPoz: Int, koraci: Int, f: Float, modifier: Modifier = Modifier) {
    val tm = rememberTextMeasurer()
    val ukupno = koraci.coerceAtLeast(1) + 1
    val lp = lovPoz.coerceIn(0, koraci.coerceAtLeast(1))

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height((34 * f).dp)
        ) {
            val w = size.width
            val h = size.height
            val kut = 7.dp.toPx()
            val okvir = 1.6.dp.toPx()
            val okvirPath = Path().apply {
                addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(kut, kut)))
            }

            clipPath(okvirPath) {
                drawRect(color = Color(0xFF0A1540), topLeft = Offset.Zero, size = Size(w, h))
                val pad = 3.dp.toPx()
                val ix = pad
                val iy = pad
                val iw = w - 2 * pad
                val ih = h - 2 * pad
                val cw = iw / ukupno
                val crta = 1.dp.toPx()
                for (i in 0 until ukupno) {
                    val x = ix + i * cw + (if (i > 0) crta else 0f)
                    val sirina = cw - (if (i > 0) crta else 0f)
                    val cetka: Brush = when {
                        i == lp && i == ukupno - 1 ->
                            Brush.verticalGradient(listOf(Color(0xFFFFD65A), Color(0xFFFF9A1E)))
                        i == lp ->
                            Brush.verticalGradient(listOf(Color(0xFFFFC94A), Color(0xFFFF8A14)))
                        i == ukupno - 1 ->
                            Brush.verticalGradient(listOf(Color(0xFF6FB0FF), Color(0xFF2E6BFF)))
                        i < lp ->
                            Brush.verticalGradient(listOf(Color(0xFFFF9A2E), Color(0xFFFF5E12)))
                        else ->
                            Brush.verticalGradient(listOf(Color(0xFF2F66DE), Color(0xFF1B3E9E)))
                    }
                    drawRect(brush = cetka, topLeft = Offset(x, iy), size = Size(sirina, ih))
                }
            }

            // Vanjski okvir
            drawRoundRect(
                color = Color(0xFFC9D6F2),
                topLeft = Offset(okvir / 2f, okvir / 2f),
                size = Size(w - okvir, h - okvir),
                cornerRadius = CornerRadius(kut, kut),
                style = Stroke(width = okvir)
            )

            // Brojevi: položaj Lovca (zlatno polje) i cilj (zadnje polje)
            val pad = 3.dp.toPx()
            val iw = w - 2 * pad
            val cw = iw / ukupno
            val ih = h - 2 * pad
            val fsPx = minOf(ih * 0.72f, cw * 0.95f)
            val stil = TextStyle(
                color = Color(0xFF1A1205),
                fontWeight = FontWeight.Black,
                fontSize = fsPx.toSp()
            )
            fun broj(i: Int) {
                val tekst = "$i"
                val mjera = tm.measure(tekst, style = stil)
                val cx = pad + i * cw + cw / 2f
                val cy = pad + ih / 2f
                drawText(
                    textMeasurer = tm,
                    text = tekst,
                    topLeft = Offset(cx - mjera.size.width / 2f, cy - mjera.size.height / 2f),
                    style = stil
                )
            }
            broj(lp)
            if (lp != ukupno - 1) broj(ukupno - 1)
        }
        Spacer(Modifier.height((4 * f).dp))
        Text(
            "😈 Lovac $lovPoz / $koraci   ·   🏁 tvoji koraci: $koraci",
            color = Color(0xFFBFD2FF), fontWeight = FontWeight.Bold, fontSize = (13 * f).sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Ploča potjere 0..7: plavi panel s poljima, igračem 🙂 i Lovcem 😈. */
@Composable
fun PlocaPotjere(igPoz: Int, lovPoz: Int, f: Float, modifier: Modifier = Modifier) {
    val oblik = RoundedCornerShape((14 * f).dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(oblik)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1B3E9E), Color(0xFF0D2366), Color(0xFF091A4E))
                )
            )
            .border(2.dp, Color(0xFF3F6FD8), oblik)
            .padding(horizontal = (8 * f).dp, vertical = (7 * f).dp)
    ) {
        Text(
            "PLOČA POTJERE  ·  ti: $igPoz  ·  Lovac: $lovPoz  ·  izlaz: ${SoloIgra.CILJ}",
            color = Color(0xFFBFD2FF), fontWeight = FontWeight.Bold, fontSize = (12.5f * f).sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height((6 * f).dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy((3 * f).dp)
        ) {
            for (i in 0..SoloIgra.CILJ) {
                val izlaz = i == SoloIgra.CILJ
                val ovdjeIg = i == igPoz
                val ovdjeLov = i == lovPoz
                val oblikPolja = RoundedCornerShape((7 * f).dp)
                val poz = when {
                    izlaz -> Color(0xFF2E6BFF)
                    ovdjeIg -> Color(0xFFFF8A1E)
                    ovdjeLov -> Color(0xFFB3262E)
                    else -> Color(0xFF132C72)
                }
                val okv = when {
                    ovdjeIg && ovdjeLov -> Zlato
                    ovdjeIg -> Color(0xFFFFD65A)
                    ovdjeLov -> Color(0xFFFF6B6B)
                    izlaz -> Color(0xFF8FBEFF)
                    else -> Color(0xFF2E4F9E)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(oblikPolja)
                        .background(poz)
                        .border(if (ovdjeIg || ovdjeLov) 2.dp else 1.dp, okv, oblikPolja)
                        .padding(vertical = (3 * f).dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (izlaz) "🏁" else "$i",
                        color = if (izlaz) Tekst else Color(0xFFDCE6FF),
                        fontWeight = FontWeight.Black, fontSize = (11 * f).sp
                    )
                    Spacer(Modifier.height((2 * f).dp))
                    Text(if (ovdjeIg) "🙂" else " ", fontSize = (15 * f).sp, lineHeight = (17 * f).sp)
                    Text(if (ovdjeLov) "😈" else " ", fontSize = (15 * f).sp, lineHeight = (17 * f).sp)
                }
            }
        }
    }
}
