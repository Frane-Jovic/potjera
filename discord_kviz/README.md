# 🎯 Hrvatska potjera — Discord kviz za više igrača (tekst + GLAS)

Bot za Discord u kojem **voditelj čita pitanja naglas**, a igrači odgovaraju u tekstualni kanal (slovo **A / B / C / D**) ili **glasom u glasovnom kanalu** — bot ih prepozna i automatski boduje. Mjeri se i brzina odgovora, vodi poredak i na kraju se objavljuje pobjednik.

U bazi je **7.541 pitanje** iz kviza "Hrvatska potjera" — svako sa svojim točnim odgovorom i 3 tematski usklađena pogrešna odgovora.

---

## 📦 Što je u mapi

| Datoteka | Čemu služi |
|---|---|
| `bot.py` | Discord bot (kviz, bodovanje, naredbe, glasovni odgovori) |
| `glas.py` | Glasovno slušanje (VAD + faster-whisper prepoznavanje govora) |
| `kviz_podaci.json` | 7.541 pitanje (točan + 3 pogrešna odgovora) |
| `requirements.txt` | Potrebni paketi (`discord.py[voice]`, `discord-ext-voice-recv`, `faster-whisper`, `numpy`) |
| `start.bat` | Dvoklik pokretanje na Windowsima |
| `token.txt` | Ovdje upisuješ token bota (ti ga stvaraš, vidi niže) |
| `kviz_iskoristeno.json` | Automatski se stvara — pamti iskorištena pitanja da se ne ponavljaju |

---

## 1️⃣ Stvaranje bota na Discordu (jednom, ~3 minute)

1. Otvori <https://discord.com/developers/applications> i klikni **New Application** → daj ime (npr. "Potjera Kviz") → **Create**.
2. U lijevom izborniku klikni **Bot** → gumb **Reset Token** → **Yes, do it!** → **Copy** (to je token bota — tajan je, ne dijeli ga).
3. Još na istoj stranici (Bot): uključi **MESSAGE CONTENT INTENT** (prekidač pod "Privileged Gateway Intents") → **Save Changes**.
4. U lijevom izborniku **OAuth2** → **URL Generator**:
   - Scopes: označi **bot**
   - Bot Permissions: označi **Send Messages**, **Embed Links**, **Read Message History**, **Add Reactions**, **Connect**, **Speak**
   - Kopiraj generirani URL na dnu stranice i otvori ga u pregledniku → odaberi svoj Discord poslužitelj (server) → **Authorize**.
5. Zalijepi token u datoteku `token.txt` (u ovoj mapi) — samo token, bez navodnika i razmaka.

> Ako bota već imaš na serveru, a glas ne radi: provjeri da ima dopuštenje **Connect** (i **View Channel**) za glasovni kanal. To možeš dodati u *Server Settings → Roles* ili ponovnim pozivom s novim permisijama (korak 1.4).

## 2️⃣ Pokretanje

- **Windows:** dvoklik na `start.bat`
- ili ručno u terminalu:

```bash
cd discord_kviz
pip install -r requirements.txt
python bot.py
```

Pri prvom pokretanju bot u pozadini učita Whisper model (`small`, ~460 MB — na ovom računalu je već preuzet pa je učitavanje brzo). Kad u terminalu piše `Prijavljen kao ...` i `[glas] Whisper model spreman.`, bot je spreman. Neka taj prozor ostane otvoren dok igrate.

---

## 3️⃣ Kako se igra

### Priprema (glas)
1. Svi uđu u **glasovni kanal** (npr. "Općenito").
2. U tekstualni kanal napiši `!kviz glas` — bot uđe u tvoj glasovni kanal i počne slušati. (Ako napišeš `!kviz start` dok si u glasovnom kanalu, bot se spoji automatski.)

### Početak
```
!kviz start 10 20
```
→ 10 pitanja, 20 sekundi po pitanju (možeš promijeniti brojeve; max 100 pitanja, 5–300 s). Tko napiše naredbu, taj je **voditelj**.

### Tijek pitanja
1. Bot objavi pitanje i četiri opcije (A, B, C, D). **Voditelj pročita pitanje naglas**.
2. **Igrači odgovaraju glasom u glasovnom kanalu** — dovoljno je izgovoriti:
   - **A**, **B**, **C** ili **D** (hrvatski: „a“, „be“, „ce“, „de“)
   - ili engleski („ej“, „bi“, „si“, „di“)
   - ili broj: „jedan“, „dva“, „tri“, „četiri“ (ili 1–4)
   - može i **cijeli odgovor** (npr. „Francuska“) — bot prepozna najsličniju opciju
   - ili, kao i prije, **upiši slovo u chat** (`A`, `B`, `C`, `D`, `1`–`4`, ili prepisani odgovor)
3. Za glasovni odgovor bot u chat napiše kratku potvrdu: `🎤 @Igrač: **B** ✅` (ili ❌), pa znaš je li te prepoznao. Za tekstualni odgovor stavi reakciju ✅/❌ na tvoju poruku.
4. Svaki igrač smije odgovoriti **samo jednom** po pitanju (i glasom i tekstom).
5. **Bodovanje:**
   - 🥇 1. točan odgovor → **3 boda**
   - 🥈 2. točan odgovor → **2 boda**
   - 🥉 3. i svaki daljnji točan → **1 bod**
   - Nakon prvog točnog odgovora ostalima ostaje još **5 sekundi** da odgovore.
6. Kad istekne vrijeme (ili svi odgovore), bot objavi točan odgovor, ko je bio točan i trenutni poredak. Nakon 4 s slijedi novo pitanje.
7. Na kraju igre bot objavi konačni poredak s pobjednikom 🏆 i **izlazi iz glasovnog kanala** (za novu igru opet `!kviz start` ili `!kviz glas`).

### Probni način (bez kviza)
Dok bot sluša (`!kviz glas`) i **ne traje kviz**, samo reci slovo — bot će odgovoriti `🎤 @Ti: »be« → prepoznato kao **B**`. Tako provjeriš da te mikrofon dobro čuje prije početka.

---

## ⌨️ Naredbe

| Naredba | Što radi |
|---|---|
| `!kviz` | Pomoć i pravila |
| `!kviz start [broj pitanja] [sekunde]` | Pokreće kviz u kanalu; ako si u glasovnom kanalu, bot se spoji i sluša (npr. `!kviz start 15 25`) |
| `!kviz glas` | Uključi/isključi glasovno odgovaranje (bot uđe u tvoj glasovni kanal / izađe) |
| `!kviz stop` | Zaustavlja kviz (samo voditelj) |
| `!kviz preskoci` | Preskače trenutno pitanje (samo voditelj) |
| `!kviz rezultati` | Prikazuje trenutni poredak |
| `!kviz reset` | Vraća sva pitanja u bazen (briše povijest iskorištenih) |

> Pitanja se ne ponavljaju dok se ne potroši svih 7.541 — bot pamti iskorištena u `kviz_iskoristeno.json`.

---

## 🎤 Kako glasovno prepoznavanje radi (i kako ga podesiti)

- Bot u glasovnom kanalu prima zvuk svakog govornika, dijeli ga na izgovore (tišina > 0,55 s = kraj izgovora) i lokalno ga prepoznaje **faster-whisper** modelom (radi bez interneta nakon prvog preuzimanja modela).
- Odgovor se upisuje ~1–2 s nakon što prestaneš govoriti (toliko traje prepoznavanje). **Odgovori čim čuješ pitanje** — odgovor vrijedi samo dok je pitanje otvoreno.
- Ako te bot ne prepoznaje (šaputanje, slab mikrofon): u terminalu ili `start.bat` postavi varijablu `KVIZ_PRAG_RMS` na manju vrijednost (npr. `set KVIZ_PRAG_RMS=0.010` prije pokretanja) ili govori glasnije/bliže mikrofonu.
- Ako se slušanje aktivira na šum u pozadini: povećaj prag (npr. `set KVIZ_PRAG_RMS=0.03`).
- Slabije računalo? Brži (ali malo manje točan) model: `set KVIZ_WHISPER_MODEL=base` ili `tiny`. Točniji: `small` (zadano) ili `medium`.
- U terminalu vidiš svaki prepoznati izgovor: `[glas] Ime: 'be'`.
- Bot prepoznaje: „a/ej“, „b/be/bi“, „c/ce/si/se“, „d/de/di/te“, „jedan/dva/tri/četiri“, „1–4“ te cijeli izgovoreni odgovor (npr. „Francuska“).

## 💡 Savjeti

- Za pravu atmosferu "Potjere": napravite glasovni kanal, voditelj čita pitanje i opcije naglas, a svi ostali odgovaraju glasom ili tipkaju u pripadni tekstualni kanal.
- Voditelj može biti i igrač — bot ne pokazuje točan odgovor dok ne završi pitanje.
- Ako bot ne reagira na tekstualne poruke: provjeri da je uključen **MESSAGE CONTENT INTENT** na Developer Portalu (korak 1.3).
- Ako se bot ne pojavljuje na serveru ili ne ulazi u glasovni kanal: ponovi korak 1.4 (URL Generator) i odobri pristup, odnosno daj mu dopuštenje **Connect** za glasovni kanal.

## ⚠️ Važno

- `token.txt` **ne dijeli** ni s kim — to je lozinka bota.
- Bot mora raditi (tvoj računalni prozor s `bot.py`) dok traje kviz — i glasovno prepoznavanje radi na tvom računalu.
