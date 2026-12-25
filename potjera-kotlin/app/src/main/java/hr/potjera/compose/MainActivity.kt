package hr.potjera.compose

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Ekrani nove Kotlin + Jetpack Compose aplikacije Potjera. */
sealed interface Ekran {
    data object Menu : Ekran
    data object Solo : Ekran
    data object Dvoboj : Ekran
    data object Host : Ekran
    data object Join : Ekran
    data object RemoteTv : Ekran
}

class MainActivity : ComponentActivity() {
    private lateinit var tts: Tts

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = Tts(this)
        // Imersivni način: preko cijelog ekrana, bez trake stanja i navigacijske trake.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        sakrijSistemkeTrake()

        setContent {
            PotjeraTheme {
                val tv = remember { jeTvUredjaj(this) }
                var ekran by remember { mutableStateOf<Ekran>(Ekran.Menu) }
                var solo by remember { mutableStateOf<SoloStanje?>(null) }
                var dvoboj by remember { mutableStateOf<DvobojStanje?>(null) }

                // Testna kuka: adb ... --es ekran dvoboj_tv  (ili dvoboj) odmah otvara Dvoboj
                LaunchedEffect(Unit) {
                    when (intent?.getStringExtra("ekran")) {
                        "dvoboj_tv" -> {
                            val ds = DvobojStanje(applicationContext.assets, tts)
                            dvoboj = ds
                            ekran = Ekran.Dvoboj
                            ds.pokreniTvHost()
                        }
                        "dvoboj" -> {
                            dvoboj = DvobojStanje(applicationContext.assets, tts)
                            ekran = Ekran.Dvoboj
                        }
                    }
                }

                BackHandler(enabled = ekran != Ekran.Menu) {
                    if (ekran == Ekran.Solo) solo?.zaustavi()
                    if (ekran == Ekran.Dvoboj) dvoboj?.zaustavi()
                    ekran = Ekran.Menu
                }

                Surface(modifier = Modifier.fillMaxSize(), color = StudioCrna) {
                    Box(Modifier.fillMaxSize()) {
                    when (ekran) {
                        Ekran.Menu -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            MenuEkran(
                                tv = tv,
                                onSolo = {
                                    solo = SoloStanje(applicationContext.assets, tts)
                                    ekran = Ekran.Solo
                                },
                                onDvoboj = {
                                    dvoboj = DvobojStanje(applicationContext.assets, tts)
                                    ekran = Ekran.Dvoboj
                                },
                                onHost = { ekran = Ekran.Host },
                                onJoin = { ekran = Ekran.Join },
                                onRemote = { ekran = Ekran.RemoteTv }
                            )
                        }
                        Ekran.Solo -> {
                            val st = solo
                            if (st != null) {
                                SoloEkran(st, tv) {
                                    st.zaustavi()
                                    ekran = Ekran.Menu
                                }
                            }
                        }
                        Ekran.Dvoboj -> {
                            val ds = dvoboj
                            if (ds != null) {
                                DvobojEkran(ds, tv) {
                                    ds.zaustavi()
                                    ekran = Ekran.Menu
                                }
                            }
                        }
                        Ekran.Host -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            HostEkran(tts) { ekran = Ekran.Menu }
                        }
                        Ekran.Join -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            JoinEkran(tts) { ekran = Ekran.Menu }
                        }
                        Ekran.RemoteTv -> Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            RemoteTvEkran(tts, tv) { ekran = Ekran.Menu }
                        }
                    }
                    // efekti za solo i dvoboj (ekipni način ih crta sam u tv.html)
                    if (ekran == Ekran.Solo || ekran == Ekran.Dvoboj) EfektiSloj()
                    }
                }
            }
        }
    }

    private fun sakrijSistemkeTrake() {
        try {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Exception) { }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) sakrijSistemkeTrake()
    }

    override fun onResume() {
        super.onResume()
        sakrijSistemkeTrake()
    }

    override fun onDestroy() {
        try { tts.shutdown() } catch (_: Exception) { }
        super.onDestroy()
    }
}
