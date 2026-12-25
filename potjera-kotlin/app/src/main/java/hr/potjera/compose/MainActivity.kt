package hr.potjera.compose

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Ekrani nove Kotlin + Jetpack Compose aplikacije Potjera. */
sealed interface Ekran {
    data object Menu : Ekran
    data object Solo : Ekran
    data object Host : Ekran
    data object Join : Ekran
    data object RemoteTv : Ekran
}

class MainActivity : ComponentActivity() {
    private lateinit var tts: Tts

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = Tts(this)
        setContent {
            PotjeraTheme {
                val tv = remember { jeTvUredjaj(this) }
                var ekran by remember { mutableStateOf<Ekran>(Ekran.Menu) }
                var solo by remember { mutableStateOf<SoloStanje?>(null) }

                BackHandler(enabled = ekran != Ekran.Menu) {
                    if (ekran == Ekran.Solo) solo?.zaustavi()
                    ekran = Ekran.Menu
                }

                Surface(modifier = Modifier.fillMaxSize().safeDrawingPadding(), color = StudioCrna) {
                    when (ekran) {
                        Ekran.Menu -> MenuEkran(
                            tv = tv,
                            onSolo = {
                                solo = SoloStanje(applicationContext.assets, tts)
                                ekran = Ekran.Solo
                            },
                            onHost = { ekran = Ekran.Host },
                            onJoin = { ekran = Ekran.Join },
                            onRemote = { ekran = Ekran.RemoteTv }
                        )
                        Ekran.Solo -> {
                            val st = solo
                            if (st != null) {
                                SoloEkran(st, tv) {
                                    st.zaustavi()
                                    ekran = Ekran.Menu
                                }
                            }
                        }
                        Ekran.Host -> HostEkran(tts) { ekran = Ekran.Menu }
                        Ekran.Join -> JoinEkran(tts) { ekran = Ekran.Menu }
                        Ekran.RemoteTv -> RemoteTvEkran(tts, tv) { ekran = Ekran.Menu }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        try { tts.shutdown() } catch (_: Exception) { }
        super.onDestroy()
    }
}
