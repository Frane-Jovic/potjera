# 🔥 POTJERA — multiplayer kviz u stilu showa, za TV i mobitele

Igra po pravilima showa **Potjera**: **TV / računalo / Android aplikacija je ekran**, a **1–4 natjecatelja igraju svojim mobitelima**
protiv **Lovca** — Lovac može biti **AI** (4 težine) ili **jedan od igrača na svom mobitelu** (uloga „😈 Lovac").

U bazi je **7.541 pitanje**; svako pitanje u igri ima **3 ponuđena odgovora (A / B / C)**.

---

## 🚀 Pokretanje (2 koraka)

1. Na računalu dvoklikni **`pokreni_potjeru.bat`** (ili u terminalu: `python server.py`).
2. U prozoru se ispišu adrese — npr.:

```
📺  TV / ekran :  http://192.168.1.50:8080/tv
📱  Mobiteli   :  http://192.168.1.50:8080/igrac
🔑  Kod sobe   :  KXQZ
```

- **TV / ekran**: otvori `.../tv` na TV-u (aplikacija Potjera ili preglednik). Na ekranu piše **QR kod**, **URL** i **kod sobe**.
- **Mobiteli**: skeniraj QR s TV-a (ili upiši `.../igrac`) → ime → uloga (**👤 Natjecatelj** ili **😈 Lovac**)
  → **kod sobe** s TV-a → **PRIDRUŽI SE**.

> ⚠️ Svi uređaji moraju biti na **istoj Wi-Fi mreži**. Prvi put Windows može pitati dopuštenje vatrozida → **Dopusti** (privatna mreža).

---

## 🎯 Aplikacija `Potjera.apk` — JEDNA aplikacija, tri načina (glavni izbornik)

Aplikacija je **native Android** (Java + Android pogledi; samo ekipni TV ekran se prikazuje u WebView-u)
i pri pokretanju nudi glavni izbornik:

1. **🎯 Igraj sam protiv Lovca** — solo igra na uređaju (jedan igrač protiv AI Lovca), bez interneta i bez drugih uređaja.
   - Težina Lovca (Lagani / Normalni / Teški / Legendarni) i tempo (Službeni 60/120 s ili Brzi 30/60 s)
     + kvačica **🔊 Čitaj pitanja naglas** (hrvatski glas preko Androidovog TextToSpeech).
   - Tijek: pojedinačno 60 s (500 € × točni, može se i preskočiti) → ponuda Lovca (niža 4 / osvojeni iznos 3 / viša 2 koraka)
     → ploča (isto pitanje za oba, tko prvi odgovori drugi ima 5 s, izlaz 7) → završna potjera (ti 120 s → koraci = 1 + točni,
     pa Lovac 120 s; na njegov promašaj imaš 5 s i Lovcu se oduzima 1 korak).
   - Gumb **🏠 Glavna stranica** (ili tipka Natrag) vraća u izbornik.
2. **📺 Igraj s ekipom (TV + mobiteli)** — aplikacija je TV ekran i sama vodi cijelu igru; **1–4 natjecatelja + Lovac
   (ili AI)** pridružuju se sa svojih mobitela preko web preglednika (ista Wi-Fi mreža): poveznica i kod sobe pišu na ekranu.
   Aplikacija na Wi-Fi mreži odgovara i na UDP traženje igre (port 8095) — vidi točku 3.
3. **🙋 Pridruži se igri (kao igrač)** — mobitel kao igrač u ekipnoj igri koju vodi TV ekran / računalo.
   - Automatski **traži igre na Wi-Fi mreži** (UDP broadcast, port 8095) i prikaže nađene sobe (npr. „192.168.1.74:8080 · kod FGAK") —
     tap na sobu odmah otvara ekran igrača s upisanim kodom.
   - Ili **ručno upiši adresu** s TV ekrana (npr. `192.168.1.74` ili `192.168.1.74:8080`, može i cijeli link
     `http://192.168.1.74:8080/igrac?kod=FGAK`) i kod sobe → **▶ PRIDRUŽI SE**.
   - Ekran igrača (`IgracActivity`) je WebView s `/igrac?kod=XXXX` s poslužitelja igre (prijava imena/uloge, pitanja, ponuda, ploča, finale,
     prijatelji) — isto kao u pregledniku, ali unutar aplikacije, preko cijelog ekrana.

Ista aplikacija radi na **mobitelu, tabletu i Android TV-u** (Android 5.0+, bez Google Play); jedini APK koji trebaš je `Potjera.apk`.

### 📺 Prilagodba za TV (Android TV / Google TV + daljinski)
- **Glavni izbornik**: na TV-u (16:9) tri kartice stoje **jedna pored druge**, tekst i razmaci su uvećani (faktor 1.35),
  fokus je zlatno obrubljen — D-pad lijevo/desno pomiče fokus, **OK** otvara.
- **Solo igra**: fokus automatski ide na bitan gumb (IGRAJ → odgovor A → ponuda → IGRAJ PONOVNO); fokusirani gumb
  ima zlatni obrub (foreground, vidljiv preko bilo koje boje gumba); D-pad gore/dolje pomiče fokus, **OK** odgovara.
- **Ekipni TV ekran** (WebView + `tv.html`): ugrađena D-pad navigacija — strelice pomiču zlatno obrubljeni fokus
  po kontrolama u lobiju, **OK/Enter**: na gumbu = klik, na selectu = sljedeća opcija (npr. tempo), na kvačici = uključi/isključi;
  na promjenu faze fokus ide na glavni gumb (▶ POČNI IGRU / 🔁 NOVA IGRA).
- TV se prepoznaje po `uiMode = TELEVISION`, Leanback značajki ili landscape ekranu ≥900 dp širine i ≤600 dp visine
  (Android TV 1080p je 960×540 dp).

---

## 👥 Prijatelji — pozovi ekipu na svoje mobitele (web)

Svaki igrač na svom mobitelu (u pregledniku, bez instalacije) ima svoju listu prijatelja:

- **Dodaj prijatelja**: u lobiju ili na ekranu s rezultatima pored svakog igrača pritisni **➕ prijatelj**
  (ili na ekranu prijave upiši ime prijatelja u polje „Ime prijatelja…" i pritisni **➕ Dodaj**).
  Lista se pamti u pregledniku (localStorage) — vrijedi i za sljedeće igre.
- **Pozovi prijatelja**: gumb **🔗 Pozovi prijatelja (pošalji link)** dijeli link s kodom sobe
  (`http://<IP>:8080/igrac?kod=ABCD`) preko Vibera/WhatsAppa/SMS-a (web share) ili ga kopira.
  Prijatelj klikne link na svom mobitelu → **kod sobe se sam upiše** → upiše ime → PRIDRUŽI SE.
- Na ekranu prijave vidiš svoje prijatelje: dodir na ime upiše ga u polje „Ime", a ako je prijatelj
  u istoj sobi piše **🟢 u sobi** (u lobiju piše i **👥 prijatelj**).
- Ista adresa s kodom sada je i u **QR kodu** na TV-u (aplikacija i PC način) — skeniranjem se kod upiše sam.

## 🌍 Igra preko interneta (bez ograničenja na istu Wi-Fi)

Kad prijatelji nisu na istoj Wi-Fi mreži, postoje **tri načina** (sve koristi isti `server.py` i isti web ekran/igrača):

### A) Tunel s računala (najbrže, ne treba server) — PC mora biti upaljen
- Dvoklikni **`pokreni_potjeru_tunel.bat`** → `server.py` sam pokrene `cloudflared` tunel i ispiše
  javni link `https://<nešto>.trycloudflare.com` (Cloudflare quick tunnel, besplatno, bez računa).
- TV ekran: otvori `http://localhost:8080/tv` na računalu (ili na TV-u/pregledniku bilo koju adresu s tunela `/tv`).
- **QR kod i poveznica na TV ekranu sami se prebace na javni https link** — prijatelji skeniraju QR ili
  otvore taj link s bilo gdje (mobitel, 4G/5G). WebSocket automatski ide preko `wss://`.
- `cloudflared` je već instaliran (`C:\Program Files (x86)\cloudflared\cloudflared.exe`); ako ga nema:
  `winget install Cloudflare.cloudflared`.
- Link je privremen (mijenja se svakim pokretanjem) i vrijedi dok je računalo upaljeno.
- **Ako igru vodi aplikacija na TV-u** (ekipni način u `Potjera.apk`), a prijatelj je izvan Wi-Fi-ja:
  na računalu pokreni `cloudflared tunnel --url http://<IP-TV-a>:8080` (npr. `http://192.168.1.128:8080`) i pošalji
  prijatelju javni link `https://…trycloudflare.com/igrac?kod=XXXX` (kod sobe piše na TV ekranu).

### B) Hostanje na serveru (VPS, npr. Hetzner / DigitalOcean) — računalo ne treba
- Na server (Ubuntu) prebaci mapu `potjera/` (`scp -r potjera korisnik@IP:~`).
- **Docker (najjednostavnije):**
  `docker build -t potjera ~/potjera`
  `docker run -d --name potjera -p 8080:8080 --restart unless-stopped potjera`
- Ili bez Dockera: `apt install python3-venv`, `python3 -m venv venv && . venv/bin/activate && pip install -r requirements.txt`,
  pa `python server.py` (kao systemd servis za stalni rad).
- TV / ekran: `http://<IP-servera>:8080/tv`; svi igrači (bilo gdje): `http://<IP-servera>:8080/igrac?kod=XXXX`.
- **HTTPS (preporučeno, zbog wss i PWA):** ispred servera stavi Caddy s domenom:
  ```
  potjera.tvoja-domena.hr {
      reverse_proxy 127.0.0.1:8080
  }
  ```
  → `https://potjera.tvoja-domena.hr/tv` i `/igrac` (Caddy sam izdaje Let's Encrypt certifikat).
- Firewall: otvori port 8080 (ili 80/443 za Caddy).

### C) Besplatni PaaS (Render.com) — bez servera i računala
- Repo s mapom `potjera/` na GitHub → Render → **New → Blueprint** → odaberi repo (`render.yaml` u mapi `potjera/`).
  Ili ručno: New → Web Service, root dir `potjera`, build `pip install -r requirements.txt`, start `python server.py`.
- Render postavlja `PORT` env — `server.py` ga čita (`POTJERA_PORT` ili `PORT`).
- Besplatni plan podržava WebSocket, ali spava nakon ~15 min neaktivnosti (prvo otvaranje ~30–60 s).
  Za ozbiljniju igru bolji je VPS (B).

> Napomena: `server.py` vodi **jednu sobu** po instanci (dovoljno za jednu ekipu).
> Android aplikacija (`Potjera.apk`) u ekipnom načinu radi na lokalnoj mreži; za internet koristi A, B ili C.

---

## 🎮 Pravila igre (kao u showu)

### 1️⃣ Pojedinačna igra
- Svaki natjecatelj **redom** odgovara na brza pitanja (A/B/C) **60 sekundi**.
- Svaki točan odgovor = **500 €** (moguće je i preskočiti pitanje gumbom ⏭).
- Broj točnih odgovora × 500 € = **osvojeni iznos** tog natjecatelja.

### 2️⃣ Ponuda Lovca
Nakon pojedinačne igre natjecatelj (uz savjet ekipe) bira jednu od tri ponude:

| Odabir | Iznos za koji igra | Prednost na ploči |
|---|---|---|
| **Niža ponuda** | otprilike pola osvojenog | **4 koraka** ispred Lovca |
| **Osvojeni iznos** | iznos iz pojedinačne igre | **3 koraka** ispred Lovca |
| **Viša ponuda** | ~1,6× osvojenog iznosa | **2 koraka** ispred Lovca |

### 3️⃣ Ploča potjere (dvoboj 1 na 1, na ISTO pitanje)
- Natjecatelj kreće na polju **prednosti** (4 / 3 / 2), Lovac kreće s polja **0**, **izlaz je polje 7**.
- **Oba igrača odgovaraju na isto pitanje** (A/B/C) — svatko na svom mobitelu.
  **Tko prvi odgovori, drugi ima 5 sekundi**; ako ne odgovori u 5 s, računa se kao netočan odgovor.
  (Sigurnosno: ako nitko ne odgovori u 30 s, runda se poništava.)
- **Točan odgovor = +1 polje**, netočan = ostaje na istom polju. Odgovori se otkrivaju tek na kraju runde.
- Ako **Lovac stigne na polje natjecatelja** (ili ga pređe) → natjecatelj je **uhvaćen**, ispada iz igre i ne osvaja ništa.
- Kad natjecatelj dođe do **izlaza (polje 7)** → prošao je ploču i ide u **završnu potjeru** s odabranim iznosom.

### 4️⃣ Završna potjera
Igraju je svi koji su prošli ploču (ekipa).
- **a) Ekipa — 120 sekundi:** ekipa odgovara na pitanja (bilo tko od finalista tapne A/B/C — vrijedi prvi odgovor).
  Svaki točan odgovor = **+1 korak**. Uz to **svaki član ekipe = +1 početni korak**
  (1 igrač → 1 korak, 4 igrača → 4 koraka).
- **b) Lovac — 120 sekundi:** Lovac odgovara na pitanja.
  - točan odgovor → Lovac **+1 korak** prema ekipi,
  - netočan odgovor → **sat se zaustavlja** i **ekipa ima 5 sekundi** odgovoriti na isto pitanje;
    ako odgovori točno → **Lovcu se oduzima 1 korak**; zatim sat nastavlja teći.
- Ako Lovac u 120 s **ne stigne** do broja koraka ekipe → **ekipa pobjeđuje** i iznos (banka) se dijeli
  na jednake dijelove među članovima ekipe u završnoj potjeri.
- Ako Lovac **stigne** do broja koraka ekipe → **uhvatio je ekipu** i ekipa ne osvaja ništa.

### Ako Lovac uhvati sva 4 natjecatelja
- U završnu potjeru ide **jedan igrač po dogovoru ekipe** — na TV-u se klikne koji.
- Banka je **zbroj svih uloga** (iznosa za koje su igrali), a eventualni dobitak se dijeli **na 4 jednaka dijela**.

---

## ⚙️ Postavke na TV-u (lobi)

- **Lovac (AI) težina**: lagani / normalni / teški / legendarni (točnost AI-ja na ploči i u finalu).
- **Tempo**: `Službeni (60 s / 120 s)` ili `Brzi (30 s / 60 s)` za bržu igru.
- **Čitaj pitanja naglas** (TTS) + izbor glasa — TV čita pitanja s ploče i u završnoj potjeri.
- Ako je jedan igrač odabrao ulogu **😈 Lovac**, AI se isključuje: on na svom mobitelu dobiva pitanja Lovca
  (na ploči i u završnoj potjeri).

### Tko što vidi
- **TV**: soba + QR, tko je na redu, pitanja i opcije, ploča s markerima, ponuda, koraci ekipe, Lovčeva potjera, rezultati.
- **Mobitel aktivnog natjecatelja**: pitanja s gumbima A/B/C, timer, gumb Preskoči, ponuda (3 gumba).
- **Mobitel Lovca (ljudski)**: pitanja za Lovca na ploči i u finalu (A/B/C).
- **Mobiteli finalista**: pitanja završne potjere + pushback (5 s).
- **Ostali**: poruka „Pratite na TV ekranu".

---

## 📺 Ekipni način u aplikaciji `Potjera.apk` — TV + mobiteli, BEZ računala

U ekipnom načinu unutar aplikacije radi **cijeli poslužitelj igre** (HTTP + WebSocket, ista logika kao u `server.py`)
i TV ekran. **Računalo ne mora biti upaljeno.**

**Instalacija na Android TV / tablet / telefon (uređaj koji je TV ekran):**
- Dopusti instalaciju iz nepoznatih izvora.
- Prenesi `Potjera.apk` na uređaj — **najsigurnije preko Wi-Fi** (WhatsApp/Viber znaju preimenovati `.apk` pa ga mobitel ne prepozna):
  na računalu dvoklikni `pokreni_apk_server.bat`, a na mobitelu (isti Wi-Fi) u pregledniku otvori adresu koju ispiše
  (npr. `http://192.168.1.168:8090/`) → **SKINI Potjera.apk** → otvori preuzeti fajl → **Instaliraj**.
  Ili: „Send files to TV", USB ili `adb install Potjera.apk`.
- Ako si APK ipak prenio preko WhatsApp/Vibera i mobitel ga ne prepoznaje, provjeri u Datotekama ime fajla —
  ako završava na `.apk.bin` ili `.zip`, preimenuj ga u `Potjera.apk` (ili skini preko Wi-Fi servera gore).
- Pokreni aplikaciju **Potjera** → odaberi **📺 Igraj s ekipom (TV + mobiteli)** → ona sama pokrene poslužitelj
  (port 8080, ako je zauzet 8081–8089) i odmah prikaže **lobi** s kodom sobe, **URL-om** i uputom za mobitele.
- **Mobiteli (1–4 natjecatelja + po želji ljudski Lovac)**: na istom Wi-Fi-ju otvori u pregledniku
  adresu koja piše na TV ekranu, npr. `http://192.168.1.50:8080/igrac` → ime → uloga → kod sobe.
- **Back / Menu / Info** na daljinskom upravljaču (ili tipka Natrag na tabletu) prikazuje dijalog s
  adresom za mobitele, kodom sobe i gumbom **Izlaz**.
- Radi na Androidu 5.0+ (API 21), bez Google Play. Aplikacija traži Wi-Fi/LAN (isti router kao mobiteli).
- **Čitanje pitanja naglas (ljudski glas):** aplikacija koristi Androidov ugrađeni govorni motor
  (**TextToSpeech**, hrvatski glas `hr-HR` — npr. Google TTS) preko JS mosta `PotjeraTTS`.
  U lobiju je uključeno kvačicom **🔊 Čitaj pitanja naglas** (glas „Hrvatski glas (Android TTS)").
  Ako uređaj nema hrvatski glas: **Postavke → Pristupačnost → Pretvaranje teksta u govor** →
  instaliraj/odaberi hrvatski (Google govorne usluge). U PC načinu (preglednik) koristi se Web Speech API.

> **QR kod u lobiju** generira se lokalno u TV ekranu (`static/qrcode.js`, MIT — Kazuhiko Arase) iz poveznice
> `http://<IP>:<port>/igrac?kod=…` — radi i u aplikaciji (standalone, bez računala) i u PC načinu. Na TV-u je
> QR veći (270 px). Skeniranjem se kod sobe upiše sam. Rezervno (ako JS ne uspije) koristi se `/qr.png` s poslužitelja.

**Na mobitelu kao aplikacija (PWA):** u Chromeu otvori `.../igrac` → ⋮ → **Dodaj na početni zaslon / Instaliraj aplikaciju**.

**PC način (i dalje radi):** `pokreni_potjeru.bat` → TV otvori `http://<IP-racunala>:8080/tv` (preglednik ili bilo koji uređaj),
mobiteli `http://<IP-racunala>:8080/igrac`. QR kod je i tada u lobiju (isti, generiran lokalno).

---

## 🔧 Podešavanja / rješavanje problema

- **Telefoni ne mogu otvoriti adresu**: ista Wi-Fi mreža (ne mobilni podaci) + dopusti Pythonu u vatrozidu.
- **`iskoristeno.json`** pamti iskorištena pitanja — možeš ga slobodno obrisati za reset.
- **Promjena porta**: `set POTJERA_PORT=9000` prije pokretanja.
- **Ponovno spajanje**: mobitel se automatski vrati u igru nakon osvježavanja stranice.
- **Nova igra**: gumb „🔁 NOVA IGRA" nakon završetka vraća sve u lobi (igrači ostaju spojeni).

---

## 📁 Što je u mapi

| Datoteka | Čemu služi |
|---|---|
| `server.py` | Server (aiohttp + WebSocket): soba, tijek igre (sve 4 faze), AI Lovac, bodovanje |
| `static/tv.html` | TV ekran: lobi + QR, pojedinačna igra, ponuda, ploča, završna potjera, kraj, TTS, D-pad navigacija |
| `static/qrcode.js` | QR generator (MIT, Kazuhiko Arase) — lokalno crta QR za lobi |
| `static/igrac.html` | Mobitel: prijava, pitanja A/B/C, ponuda, ploča, pushback, finale |
| `static/index.html` | Početna stranica (odabir: TV ili mobitel) |
| `static/manifest.webmanifest`, `icon-*.png`, `sw.js` | PWA (instalacija na mobitel) |
| `kviz_podaci.json` | 7.541 pitanje s odgovorima |
| `pokreni_potjeru.bat` | Dvoklik pokretanje servera (Wi-Fi / LAN) |
| `pokreni_apk_server.bat`, `apk_server.py` | Mali HTTP server (port 8090) za sigurno skidanje `Potjera.apk` na mobitel preko Wi-Fi |
| `pokreni_potjeru_tunel.bat` | Dvoklik pokretanje servera + javni Cloudflare tunel (igra preko interneta) |
| `requirements.txt` | `aiohttp`, `qrcode`, `pillow` |
| `Potjera.apk` | **Android aplikacija (jedna, sve u jednoj)**: glavni izbornik → 🎯 solo protiv Lovca (native igra) ili 📺 ekipa (TV + mobiteli preko weba); ne treba računalo |
| `android/` | Izvorni kod aplikacije (Java): `MenuActivity`, `MainActivity` (TV + poslužitelj), `solo/` (`SoloActivity`, `SoloIgra`, `Pitanja`), `Json`, `PotjeraIgra`, `PotjeraServer`; `desktop/` (testovi `Glavni`, `TestSolo`); `build_apk.py` |

---

## 🛠️ Ponovna izgradnja APK-a

```
python potjera/android/build_apk.py
```

Treba JDK 17 + Android SDK build-tools 34 + `android.jar` (zadano u `potjera_build` scratch mape,
ili postavi `POTJERA_TOOLCHAIN`). Skripta slaže `assets/` iz `static/` + `kviz_podaci.json`, kompajlira
Javu (`android/src/hr/potjera/*.java` i `android/src/hr/potjera/solo/*.java`), d8 → `classes.dex`, potpiše i izbaci `potjera/Potjera.apk`.

Desktop testovi logike (bez Androida):
- `java -cp <out> hr.potjera.solo.TestSolo potjera/kviz_podaci.json` — solo motor (5 scenarija: pobjeda, uhvaćen na ploči, poraz u finalu, pushback, preskakanje)
- `test_java.py` — ekipni motor (3 scenarija preko WebSocketa).

---

## 🧪 Kako radi (za znatiželjne)

- Server drži jednu sobu s 4-slovnim kodom; TV i mobiteli imaju WebSocket vezu (`/ws`).
- **Faze (`faza` u snapshotu)**: `lobby` → `pojed_pitanja` → `pojed_ponuda` → `ploca` → `ploca_ishod`
  (ponavlja se za svakog natjecatelja) → `final_priprema` → `final_ekipa` → `final_lovac` → `kraj`.
- Nakon svake promjene svima se šalje `stanje` (snapshot). Tijekom pitanja snapshot **ne sadrži točan odgovor**;
  otkriva se tek u fazi otkrivanja (`rezultat`, `pojed.zadnji`, `final.zadnji`, `final.rezultat`).
- Poruke prema serveru: `tv_hello`, `pridruzi`, `odgovor {opcija}` (0–2, ili −1 = preskoči u pojedinačnoj),
  `ponuda {izbor: niza|srednja|visa}`, `pocni {tezina, tempo}`, `odaberi_finalistu {token}`, `nova_igra`.
- AI Lovac: na ploči `TEZINE` (točnost 45/60/75/90 % + kašnjenje), u finalu `FIN_TEZINE` (brži ritam).
- Konstante vremena su na vrhu `server.py` (npr. `SEK_PLOCA_5 = 5`, `SEK_PLOCA_PRVI = 30`, `SEK_PUSHBACK = 5`, `PLOCA_CILJ = 7`).
- Na ploči: `ploca.prvi` = ko je prvi odgovorio (`igrac`/`lovac`), `ploca.preostalo` = preostalo vrijeme runde
  (30 s za prvi odgovor, pa 5 s za drugoga), `ploca.rezultat` = otkrivanje na kraju runde.
