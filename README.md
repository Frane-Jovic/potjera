# Potjera — kviz u stilu showa

Monorepo s aplikacijama i alatima za kviz **Potjera** (The Chase): solo igra protiv AI Lovca, ekipna igra (TV + mobiteli), Discord bot i samostalni HTML kvizovi.

## Sadržaj

| Mapa | Što je |
|---|---|
| [`potjera-kotlin/`](potjera-kotlin/) | **Nova Android aplikacija** — Kotlin + Jetpack Compose: solo protiv Lovca, ekipno (TV + mobiteli), TTS na hrvatskom, studijski dizajn |
| [`potjera/`](potjera/) | Starija Android aplikacija (Java/Views) + web TV/igrač (`static/`) + Python poslužitelj (`server.py`), Docker i Render konfiguracija |
| [`discord_kviz/`](discord_kviz/) | Discord bot za igranje kviza preko Discorda (igrači govore A/B/C, bot prepoznaje) |
| [`html-kviz/`](html-kviz/) | Samostalni HTML kvizovi (čitač pitanja s 5 s timerom) + baza pitanja i odgovora |
| [`dist/`](dist/) | Gotovi APK-ovi: `PotjeraKotlin.apk` (nova aplikacija) i `Potjera-legacy.apk` (stara) |

## Preuzimanje APK-a

- Nova aplikacija: [`dist/PotjeraKotlin.apk`](dist/PotjeraKotlin.apk)
- Stara aplikacija: [`dist/Potjera-legacy.apk`](dist/Potjera-legacy.apk)

## Build nove aplikacije (`potjera-kotlin/`)

Zahtjevi: JDK 17, Android SDK s platformom `android-35`.

```bash
export JAVA_HOME=/putanja/do/jdk-17
export ANDROID_HOME=/putanja/do/android-sdk
gradle -p potjera-kotlin assembleDebug      # debug APK
gradle -p potjera-kotlin assembleRelease    # release APK
gradle -p potjera-kotlin testDebugUnitTest  # JVM testovi solo enginea (6 testova)
```

- APK izlazi u `potjera-kotlin/app/build/outputs/apk/`.
- `local.properties` (putanja do SDK-a) nije u repou — stvara se lokalno.
- `potjera-kotlin/app/build.gradle.kts` koristi lokalni keystore (`signingConfigs.potjera`); prilagodi putanju ili koristi svoj keystore za potpisivanje.
- Detalji o načinima igre i arhitekturi: [`potjera/README.md`](potjera/README.md).

## Ekipna igra / poslužitelj (starija varijanta)

- Lokalno: `python potjera/server.py` (TV i igrači preko web preglednika).
- U oblaku: `potjera/Dockerfile` i `potjera/render.yaml` (npr. Render, VPS ili tunel).

## Napomene

- `discord_kviz/token.txt` (Discord bot token) **nije** u repou — dodaj ga lokalno.
- Baza pitanja je u `potjera/kviz_podaci.json` i kopijama u ostalim mapama.
