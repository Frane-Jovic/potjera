package hr.potjera.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Gumb u stilu Potjere: zaobljen, s okvirom; na TV-u (fokus s daljinskog) zlatni obrub. */
@Composable
fun Gumb(
    tekst: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pozadina: Color = Gumb,
    okvir: Color = Okvir,
    bojaTeksta: Color = Tekst,
    velicina: TextUnit = 18.sp,
    paddingV: Dp = 14.dp,
    paddingH: Dp = 16.dp,
    omogucen: Boolean = true,
    focusRequester: FocusRequester? = null,
    poravnanje: Alignment = Alignment.Center
) {
    val inter = remember { MutableInteractionSource() }
    val fokus by inter.collectIsFocusedAsState()
    val oblik = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(oblik)
            .background(if (omogucen) pozadina else pozadina.copy(alpha = 0.55f))
            .border(if (fokus) 3.dp else 1.5.dp, if (fokus) Zlato else okvir, oblik)
            .clickable(interactionSource = inter, indication = null, enabled = omogucen, onClick = onClick)
            .padding(PaddingValues(horizontal = paddingH, vertical = paddingV)),
        contentAlignment = poravnanje
    ) {
        Text(
            text = tekst,
            color = if (omogucen) bojaTeksta else bojaTeksta.copy(alpha = 0.55f),
            fontSize = velicina,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    }
}

/** Velika kartica-gumb u glavnom izborniku (mijenja boju okvira kad ima fokus). */
@Composable
fun Karta(
    naslov: String,
    opis: String,
    faktor: Float,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val inter = remember { MutableInteractionSource() }
    val fokus by inter.collectIsFocusedAsState()
    val oblik = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(oblik)
            .background(if (fokus) Odabrano else Color(0xE0101E4E))
            .border(if (fokus) 3.dp else 2.dp, if (fokus) Zlato else Color(0xFF2E4F9E), oblik)
            .clickable(interactionSource = inter, indication = null, onClick = onClick)
            .padding(horizontal = (18 * faktor).dp, vertical = (16 * faktor).dp)
    ) {
        Text(naslov, color = Tekst, fontSize = (20 * faktor).sp, fontWeight = FontWeight.Bold, lineHeight = (25 * faktor).sp)
        Spacer(Modifier.height((6 * faktor).dp))
        Text(opis, color = Prigusen, fontSize = (14.5f * faktor).sp, lineHeight = (19 * faktor).sp)
    }
}
