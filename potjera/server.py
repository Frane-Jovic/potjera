#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
POTJERA — multiplayer kviz u stilu TV showa "Potjera": TV ekran + mobilni telefoni.

Pokretanje:
    python server.py            (ili dvoklik na pokreni_potjeru.bat)

TV / ekran :  http://<IP-racunala>:8080/tv
Mobiteli   :  http://<IP-racunala>:8080/igrac   (ili skeniraj QR s TV-a)

PRAVILA (kao u showu):
  1) POJEDINAČNA IGRA — svaki natjecatelj redom odgovara na brza pitanja (A/B/C)
     60 sekundi. Svaki točan odgovor = 500 EUR.
  2) PONUDA LOVCA — natjecatelj bira:
       niža ponuda   ->  4 koraka prednosti na ploči
       osvojeni iznos->  3 koraka prednosti
       viša ponuda   ->  2 koraka prednosti
  3) PLOČA POTJERE — dvoboj 1 na 1: natjecatelj i lovac odgovaraju na svoja pitanja.
     Točan odgovor = +1 polje prema izlazu (polje 8). Natjecatelj nema vremensko
     ograničenje dok lovac ne odgovori — tada ima još 5 sekundi. Ako lovac stigne
     na polje natjecatelja, natjecatelj je uhvaćen i ispada (ne osvaja ništa).
     Kad natjecatelj dođe do izlaza, prolazi u završnu potjeru s odabranim iznosom.
  4) ZAVRŠNA POTJERA:
       a) EKIPA (120 s): svaki točan odgovor = +1 korak; svaki član ekipe = +1
          početni korak.
       b) LOVAC (120 s): točan odgovor = lovac +1 korak prema ekipi; netočan =
          ekipa dobiva 5 s za odgovor na isto pitanje — ako odgovori točno,
          lovcu se oduzima 1 korak.
       Ako lovac u 120 s ne dođe do broja koraka ekipe -> ekipa pobjeđuje i
       dijeli iznos na jednake dijelove. Inače je lovac uhvatio ekipu.
  Ako lovac uhvati sva 4 natjecatelja, TV bira jednog koji ide u završnu potjeru;
  on igra za četvrtinu ukupnog iznosa, a dobitak se dijeli na 4 jednaka dijela.
"""

import asyncio
import io
import json
import math
import os
import random
import re
import shutil
import socket
import subprocess
import sys
import threading
import time
from pathlib import Path

from aiohttp import web, WSMsgType

BASE = Path(__file__).resolve().parent
STATIC = BASE / "static"
PODACI = BASE / "kviz_podaci.json"
ISKORISTENO = BASE / "iskoristeno.json"

PORT = int(os.environ.get("POTJERA_PORT") or os.environ.get("PORT") or "8080")
MAX_IGRACA = 4
N_OPCIJA = 3                 # A, B, C
POENI_POJED = 500            # eura po točnom odgovoru u pojedinačnoj igri

TEMPA = {
    "standard": {"pojed": 60.0, "finale": 120.0},
    "brzo":     {"pojed": 30.0, "finale": 60.0},
}

TEZINE = {                    # AI lovac na ploči (i u pojedinačnoj fazi)
    "lagani":     {"p": 0.45, "od": (4.0, 9.0)},
    "normalni":   {"p": 0.60, "od": (3.0, 8.0)},
    "teški":      {"p": 0.75, "od": (2.5, 6.5)},
    "legendarni": {"p": 0.90, "od": (1.5, 4.5)},
}

FIN_TEZINE = {                # AI lovac u završnoj potjeri (brži ritam)
    "lagani":     {"p": 0.50, "od": (3.2, 5.6)},
    "normalni":   {"p": 0.64, "od": (2.4, 4.8)},
    "teški":      {"p": 0.78, "od": (2.0, 4.0)},
    "legendarni": {"p": 0.90, "od": (1.6, 3.4)},
}

PLOCA_CILJ = 7               # izlaz s ploče (lovac kreće s polja 0)
PREDNOST = {"niza": 4, "srednja": 3, "visa": 2}
SEK_PLOCA_5 = 5.0            # tko drugi odgovara na isto pitanje ima 5 s
SEK_PLOCA_PRVI = 30.0        # sigurnosni limit za prvi odgovor u rundi (u showu ga nema)
SEK_PUSHBACK = 5.0           # ekipa u završnoj potjeri ima 5 s za odgovor
SEK_REVEAL = 2.0             # prikaz točnog odgovora na ploči
SEK_REVEAL_LOVAC = 0.9       # stanka nakon lovčevog točnog odgovora u finalu
SEK_REVEAL_PUSH = 1.4        # stanka nakon pushbacka u finalu
SEK_ISHOD = 3.5              # poruka o ishodu ploče
SEK_PONUDA_PAUZA = 1.6      # koliko se vidi odabrana ponuda
SEK_PRIJED_FINALA = 4.0      # priprema završne potjere
SEK_BIRANJE_FINALISTE = 45.0 # koliko TV ima za odabir ako su svi uhvaćeni


def ucitaj_pitanja():
    with open(PODACI, encoding="utf-8") as f:
        return json.load(f)


def lan_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


def pripremi_pitanje(q):
    """Pitanje s N_OPCIJA opcija (A/B/C) — ispravan odgovor je uvijek među njima."""
    ostale = [o for o in q["opts"] if o != q["a"]]
    random.shuffle(ostale)
    opts = list(dict.fromkeys(ostale[: N_OPCIJA - 1] + [q["a"]]))
    random.shuffle(opts)
    return {"id": q["id"], "q": q["q"], "opts": opts, "a_index": opts.index(q["a"])}


class Igrac:
    def __init__(self, token, ime, uloga, ws=None):
        self.token = token
        self.ime = ime
        self.uloga = uloga          # "igrac" | "lovac"
        self.ws = ws
        # --- natjecatelj kroz igru ---
        self.zarada = 0             # osvojeno u pojedinačnoj igri (500 po točnom)
        self.odigrao = False        # je li odigrao svoj pojedinačni dio
        self.ponuda = None          # "niza" | "srednja" | "visa"
        self.ulog = 0               # iznos za koji igra ploču / završnu potjeru
        self.prednost = 0           # koraka prednosti na ploči (4/3/2)
        self.ispao = False          # lovac ga uhvatio na ploči
        self.u_finalu = False       # prošao ploču
        self.finalist = False       # igra završnu potjeru

    def javno(self):
        return {
            "id": self.token, "ime": self.ime, "uloga": self.uloga,
            "spojen": self.ws is not None,
            "zarada": self.zarada, "odigrao": self.odigrao, "ponuda": self.ponuda,
            "ulog": self.ulog, "prednost": self.prednost,
            "ispao": self.ispao, "u_finalu": self.u_finalu, "finalist": self.finalist,
        }


class Igra:
    def __init__(self, pitanja, url_igrac=""):
        self.sva_pitanja = pitanja
        self.url_igrac = url_igrac
        self.kod = "".join(random.choice("ABCDEFGHJKLMNPQRSTUVWXYZ") for _ in range(4))
        # poveznica za mobitele nosi i kod sobe -> klikom se kod sam upiše (QR/link poziva)
        if self.url_igrac and "kod=" not in self.url_igrac:
            self.url_igrac += ("&" if "?" in self.url_igrac else "?") + "kod=" + self.kod
        self.loop = None
        self.igraci = {}            # token -> Igrac
        self.tv = None              # WebSocketResponse TV-ja
        self.faza = "lobby"
        self.postavke = {"tezina": "normalni", "tempo": "standard"}
        self.pobjednik = None       # "ekipa" | "lovac"
        self.lovac_ai = True
        self.zadatak = None

        # redoslijed natjecanja
        self.red = []               # tokeni natjecatelja
        self.red_idx = -1
        self.aktivni = None         # token natjecatelja koji je na potezu

        # 1) pojedinačna igra
        self.pojed_pitanje = None
        self.pojed_deadline = 0.0
        self.pojed_tocnih = 0
        self.pojed_redni = 0
        self.pojed_zadnji = None
        self.pojed_odgovor = None

        # 2) ponuda
        self.ponuda = None

        # 3) ploča potjere — oba igrača odgovaraju na ISTO pitanje
        self.ploca_cilj = PLOCA_CILJ
        self.ploca_igrac_poz = 0
        self.ploca_lovac_poz = 0
        self.ploca_runda = 0
        self.ploca_pit = None
        self.ploca_igrac_odg = None
        self.ploca_lovac_odg = None
        self.ploca_prvi = None           # "igrac" | "lovac" — tko je prvi odgovorio
        self.ploca_deadline = 0.0        # rok za prvog (30 s) odnosno za drugog (5 s)
        self.ploca_potfaza = "pitanja"   # pitanja | otkrivanje
        self.ploca_rezultat = None
        self.ploca_ishod = None

        # 4) završna potjera
        self.finalisti = []
        self.svi_uhvaceni = False
        self.finalist_bira = None
        self.ev_finalist = asyncio.Event()
        self.banka = 0
        self.po_osobi = 0
        self.fin_pitanje = None
        self.fin_ekipa_deadline = 0.0
        self.fin_tocnih = 0
        self.fin_redni = 0
        self.fin_zadnji = None
        self.fin_odgovor = None
        self.fin_odgovor_ime = ""
        self.fin_koraci = 0
        self.fin_lovac_poz = 0
        self.fin_lovac_deadline = 0.0
        self.fin_lovac_pit = None
        self.fin_lovac_odg = None
        self.fin_potfaza = "pitanje"     # pitanje | pushback | otkrivanje
        self.fin_push_deadline = 0.0
        self.fin_push_odg = None
        self.fin_push_ime = ""
        self.fin_rezultat = None
        self.fin_redni_lovac = 0

        self.iskoristeno = self._ucitaj_iskoristeno()

    # ---------------- iskorištena pitanja ----------------
    def _ucitaj_iskoristeno(self):
        try:
            return set(json.loads(ISKORISTENO.read_text(encoding="utf-8")))
        except Exception:
            return set()

    def _spremi_iskoristeno(self):
        try:
            ISKORISTENO.write_text(json.dumps(sorted(self.iskoristeno)), encoding="utf-8")
        except Exception:
            pass

    def _izaberi_pitanje(self):
        kandidati = [q for q in self.sva_pitanja if q["id"] not in self.iskoristeno]
        if not kandidati:
            self.iskoristeno = set()
            kandidati = list(self.sva_pitanja)
        q = random.choice(kandidati)
        self.iskoristeno.add(q["id"])
        self._spremi_iskoristeno()
        return pripremi_pitanje(q)

    # ---------------- pomoćno ----------------
    def _lovac(self):
        for p in self.igraci.values():
            if p.uloga == "lovac":
                return p
        return None

    def _natjecatelji(self):
        return [p for p in self.igraci.values() if p.uloga == "igrac"]

    def _finalisti_obj(self):
        return [self.igraci[t] for t in self.finalisti if t in self.igraci]

    @staticmethod
    def _javno_pit(pit):
        if not pit:
            return None
        return {"id": pit["id"], "q": pit["q"], "opts": list(pit["opts"])}

    # ---------------- snapshot / slanje ----------------
    def _snap_ploca(self, potfaza):
        return {
            "cilj": self.ploca_cilj,
            "igrac_poz": self.ploca_igrac_poz,
            "lovac_poz": self.ploca_lovac_poz,
            "runda": self.ploca_runda,
            "potfaza": potfaza,
            "pit": self._javno_pit(self.ploca_pit),
            "igrac_odg": self.ploca_igrac_odg,
            "lovac_odg": self.ploca_lovac_odg,
            "prvi": self.ploca_prvi,
            "preostalo": (max(0.0, self.ploca_deadline - time.time()) if potfaza == "pitanja" else None),
            "rezultat": self.ploca_rezultat,
            "ishod": None,
        }

    def snap(self):
        lov = self._lovac()
        d = {
            "tip": "stanje",
            "faza": self.faza,
            "kod": self.kod,
            "url_igrac": self.url_igrac,
            "igraci": [p.javno() for p in self.igraci.values()],
            "lovac_ai": self.lovac_ai,
            "lovac_ime": lov.ime if lov is not None else "Lovac (AI)",
            "postavke": self.postavke,
            "red": list(self.red),
            "red_idx": self.red_idx,
            "aktivni": self.aktivni,
            "finalisti": list(self.finalisti),
            "svi_uhvaceni": self.svi_uhvaceni,
            "banka": self.banka,
            "po_osobi": self.po_osobi,
            "pobjednik": self.pobjednik,
        }
        f = self.faza
        if f == "pojed_pitanja":
            d["pitanje"] = self._javno_pit(self.pojed_pitanje)
            d["preostalo"] = max(0.0, self.pojed_deadline - time.time())
            d["pojed"] = {"tocnih": self.pojed_tocnih, "redni": self.pojed_redni,
                          "zadnji": self.pojed_zadnji}
        elif f == "pojed_ponuda":
            d["ponuda"] = self.ponuda
            d["ponuda_izbor"] = (self.igraci[self.aktivni].ponuda
                                 if self.aktivni in self.igraci else None)
        elif f == "ploca":
            d["ploca"] = self._snap_ploca("pitanja" if self.ploca_potfaza == "pitanja" else "otkrivanje")
        elif f == "ploca_ishod":
            d["ploca"] = self._snap_ploca("ishod")
            d["ploca"]["ishod"] = self.ploca_ishod
        elif f == "final_priprema":
            d["bira_finalistu"] = bool(self.svi_uhvaceni and self.finalist_bira is None)
        elif f == "final_ekipa":
            d["pitanje"] = self._javno_pit(self.fin_pitanje)
            d["preostalo"] = max(0.0, self.fin_ekipa_deadline - time.time())
            d["final"] = {"tocnih": self.fin_tocnih, "redni": self.fin_redni,
                          "zadnji": self.fin_zadnji,
                          "koraci": len(self.finalisti) + self.fin_tocnih}
        elif f == "final_lovac":
            d["final"] = {
                "koraci": self.fin_koraci,
                "lovac_poz": self.fin_lovac_poz,
                "potfaza": self.fin_potfaza,
                "pit": self._javno_pit(self.fin_lovac_pit),
                "lovac_odg": self.fin_lovac_odg,
                "push_odg": self.fin_push_odg,
                "push_ime": self.fin_push_ime,
                "preostalo": max(0.0, self.fin_lovac_deadline - time.time()),
                "push_preostalo": (max(0.0, self.fin_push_deadline - time.time())
                                   if self.fin_potfaza == "pushback" else None),
                "rezultat": self.fin_rezultat,
                "redni": self.fin_redni_lovac,
            }
        return d

    async def broadcast(self):
        data = json.dumps(self.snap(), ensure_ascii=False)
        if self.tv is not None and not self.tv.closed:
            try:
                await self.tv.send_str(data)
            except Exception:
                self.tv = None
        for p in list(self.igraci.values()):
            if p.ws is not None and not p.ws.closed:
                try:
                    await p.ws.send_str(data)
                except Exception:
                    p.ws = None

    async def posalji_tv(self, obj):
        if self.tv is not None and not self.tv.closed:
            try:
                await self.tv.send_str(json.dumps(obj, ensure_ascii=False))
            except Exception:
                self.tv = None

    # ---------------- start / reset ----------------
    async def pocni_igru(self, postavke):
        if self.faza != "lobby":
            await self.posalji_tv({"tip": "greska", "poruka": "Igra je već u tijeku."})
            return
        natj = self._natjecatelji()
        if not natj:
            await self.posalji_tv({"tip": "greska", "poruka": "Potreban je barem jedan igrač (natjecatelj)."})
            return
        postavke = postavke or {}
        tezina = str(postavke.get("tezina", "normalni"))
        if tezina not in TEZINE:
            tezina = "normalni"
        tempo = str(postavke.get("tempo", "standard"))
        if tempo not in TEMPA:
            tempo = "standard"
        self.postavke = {"tezina": tezina, "tempo": tempo}
        self.lovac_ai = self._lovac() is None
        self.red = [p.token for p in natj]
        self.red_idx = -1
        self.aktivni = None
        self.pobjednik = None
        self.finalisti = []
        self.svi_uhvaceni = False
        self.finalist_bira = None
        self.banka = 0
        self.po_osobi = 0
        self.ploca_rezultat = None
        self.ploca_ishod = None
        self.ploca_pit = None
        self.fin_rezultat = None
        self.pojed_zadnji = None
        self.fin_zadnji = None
        for p in self.igraci.values():
            self._reset_igraca(p)
        self.zadatak = asyncio.create_task(self._tijek_igre())

    @staticmethod
    def _reset_igraca(p):
        p.zarada = 0
        p.odigrao = False
        p.ponuda = None
        p.ulog = 0
        p.prednost = 0
        p.ispao = False
        p.u_finalu = False
        p.finalist = False

    async def nova_igra(self):
        if self.zadatak and not self.zadatak.done():
            self.zadatak.cancel()
        self.zadatak = None
        self.faza = "lobby"
        self.pobjednik = None
        self.red = []
        self.red_idx = -1
        self.aktivni = None
        self.finalisti = []
        self.svi_uhvaceni = False
        self.finalist_bira = None
        self.banka = 0
        self.po_osobi = 0
        self.pojed_pitanje = None
        self.pojed_zadnji = None
        self.ponuda = None
        self.ploca_pit = None
        self.ploca_rezultat = None
        self.ploca_ishod = None
        self.fin_pitanje = None
        self.fin_lovac_pit = None
        self.fin_rezultat = None
        self.fin_zadnji = None
        for p in self.igraci.values():
            self._reset_igraca(p)
        self.lovac_ai = self._lovac() is None
        await self.broadcast()

    # ============================================================
    #  TIJEK IGRE
    # ============================================================
    async def _tijek_igre(self):
        try:
            for i, tok in enumerate(self.red):
                if tok not in self.igraci:
                    continue
                self.red_idx = i
                self.aktivni = tok
                await self._pojed_pitanja()
                await self._ponuda()
                await self._ploca()
                await self._ploca_ishod()
            await self._final_priprema()
            await self._final_ekipa()
            await self._final_lovac()
            self.faza = "kraj"
            await self.broadcast()
        except asyncio.CancelledError:
            raise
        except Exception as e:
            print("[greška u tijeku igre]", repr(e))

    # ---------------- 1) pojedinačna igra (brza pitanja) ----------------
    async def _pojed_pitanja(self):
        p = self.igraci[self.aktivni]
        sek = TEMPA[self.postavke["tempo"]]["pojed"]
        self.faza = "pojed_pitanja"
        self.pojed_tocnih = 0
        self.pojed_redni = 0
        self.pojed_zadnji = None
        self.pojed_odgovor = None
        self.pojed_pitanje = self._izaberi_pitanje()
        self.pojed_deadline = time.time() + sek
        p.zarada = 0
        await self.broadcast()

        while True:
            preostalo = self.pojed_deadline - time.time()
            if preostalo <= 0:
                break
            await asyncio.sleep(min(0.06, preostalo))
            if self.pojed_odgovor is None:
                continue
            odg = self.pojed_odgovor
            self.pojed_odgovor = None
            a_idx = self.pojed_pitanje["a_index"]
            tocno = (odg == a_idx)
            if tocno:
                self.pojed_tocnih += 1
            self.pojed_zadnji = {"tocno": tocno, "tocan": a_idx,
                                 "odabrano": odg if odg >= 0 else None}
            self.pojed_redni += 1
            p.zarada = self.pojed_tocnih * POENI_POJED
            if time.time() >= self.pojed_deadline:
                break
            self.pojed_pitanje = self._izaberi_pitanje()
            await self.broadcast()

        p.zarada = self.pojed_tocnih * POENI_POJED
        p.odigrao = True
        await self.broadcast()

    # ---------------- 2) ponuda lovca ----------------
    async def _ponuda(self):
        p = self.igraci[self.aktivni]
        c = self.pojed_tocnih
        zarada = c * POENI_POJED
        niza = (c // 2) * POENI_POJED
        if c > 0 and niza >= zarada:
            niza = max(0, zarada - POENI_POJED)
        visa = int(math.ceil(c * 1.6)) * POENI_POJED
        if visa <= zarada:
            visa = zarada + POENI_POJED
        self.ponuda = {"zarada": zarada, "niza": niza, "srednja": zarada,
                       "visa": visa, "tocnih": c}
        p.ponuda = None
        self.faza = "pojed_ponuda"
        await self.broadcast()
        while p.ponuda is None:
            await asyncio.sleep(0.08)
        izb = p.ponuda
        p.ulog = self.ponuda[izb]
        p.prednost = PREDNOST[izb]
        await self.broadcast()
        await asyncio.sleep(SEK_PONUDA_PAUZA)

    # ---------------- 3) ploča potjere ----------------
    async def _ploca(self):
        """Oba igrača (natjecatelj i lovac) odgovaraju na ISTO pitanje.
        Tko prvi odgovori, drugi ima 5 s; ako ne odgovori — računa se kao netočno."""
        p = self.igraci[self.aktivni]
        tez = TEZINE[self.postavke["tezina"]]
        self.faza = "ploca"
        self.ploca_igrac_poz = p.prednost
        self.ploca_lovac_poz = 0
        self.ploca_cilj = PLOCA_CILJ
        self.ploca_runda = 0
        self.ploca_rezultat = None
        self.ploca_potfaza = "pitanja"
        ishod = None

        while ishod is None:
            self.ploca_runda += 1
            self.ploca_pit = self._izaberi_pitanje()
            self.ploca_igrac_odg = None
            self.ploca_lovac_odg = None
            self.ploca_prvi = None
            self.ploca_deadline = time.time() + SEK_PLOCA_PRVI
            self.ploca_potfaza = "pitanja"
            self.ploca_rezultat = None
            ai_vrijeme = None
            ai_opcija = None
            if self.lovac_ai:
                ai_vrijeme = time.time() + random.uniform(*tez["od"])
                if random.random() < tez["p"]:
                    ai_opcija = self.ploca_pit["a_index"]
                else:
                    ai_opcija = random.choice([i for i in range(N_OPCIJA)
                                               if i != self.ploca_pit["a_index"]])
            await self.broadcast()

            while True:
                await asyncio.sleep(0.05)
                now = time.time()
                # 1) isteklo vrijeme: prvom odgovoru (30 s) ili drugom (5 s nakon prvog)
                if now >= self.ploca_deadline:
                    if self.ploca_igrac_odg is None:
                        self.ploca_igrac_odg = -1
                    if self.ploca_lovac_odg is None:
                        self.ploca_lovac_odg = -1
                    break
                # 2) AI lovac odgovara po svom planu
                if self.lovac_ai and self.ploca_lovac_odg is None and now >= ai_vrijeme:
                    self.ploca_lovac_odg = ai_opcija
                # 3) prvi odgovor -> drugi ima 5 s
                if self.ploca_prvi is None and (self.ploca_igrac_odg is not None
                                                or self.ploca_lovac_odg is not None):
                    self.ploca_prvi = "igrac" if self.ploca_igrac_odg is not None else "lovac"
                    self.ploca_deadline = now + SEK_PLOCA_5
                    await self.broadcast()
                # 4) oba su odgovorila -> runda je gotova
                if self.ploca_igrac_odg is not None and self.ploca_lovac_odg is not None:
                    break

            # ocjena runde: točan odgovor = +1 polje (netočan = ostaje)
            a_idx = self.ploca_pit["a_index"]
            if self.ploca_igrac_odg == a_idx:
                self.ploca_igrac_poz += 1
            if self.ploca_lovac_odg == a_idx:
                self.ploca_lovac_poz += 1
            if self.ploca_igrac_poz >= self.ploca_cilj:
                ishod = "pobjeda"
            elif self.ploca_lovac_poz >= self.ploca_igrac_poz:
                ishod = "uhvacen"
            else:
                ishod = "kraj_runde"

            self.ploca_potfaza = "otkrivanje"
            self.ploca_rezultat = {
                "tocan": a_idx,
                "igrac_odg": self.ploca_igrac_odg if (self.ploca_igrac_odg or -1) >= 0 else None,
                "lovac_odg": self.ploca_lovac_odg if (self.ploca_lovac_odg or -1) >= 0 else None,
                "prvi": self.ploca_prvi,
                "ishod": ishod,
            }
            await self.broadcast()
            await asyncio.sleep(SEK_REVEAL)
            if ishod == "kraj_runde":
                ishod = None

        if ishod == "pobjeda":
            p.u_finalu = True
            self.ploca_ishod = {"tip": "prosao", "id": p.token, "ime": p.ime,
                                "ulog": p.ulog, "igrac_poz": self.ploca_igrac_poz,
                                "lovac_poz": self.ploca_lovac_poz}
        else:
            p.ispao = True
            self.ploca_ishod = {"tip": "uhvacen", "id": p.token, "ime": p.ime,
                                "ulog": p.ulog, "igrac_poz": self.ploca_igrac_poz,
                                "lovac_poz": self.ploca_lovac_poz}
        await self.broadcast()

    async def _ploca_ishod(self):
        self.faza = "ploca_ishod"
        await self.broadcast()
        await asyncio.sleep(SEK_ISHOD)

    # ---------------- 4) završna potjera — priprema ----------------
    async def _final_priprema(self):
        self.faza = "final_priprema"
        svi = [self.igraci[t] for t in self.red if t in self.igraci]
        self.finalisti = [p.token for p in svi if p.u_finalu]
        self.svi_uhvaceni = False
        self.finalist_bira = None
        if not svi:
            return
        if not self.finalisti:
            # lovac je uhvatio sve -> ekipa (TV) bira jednoga
            self.svi_uhvaceni = True
            self.ev_finalist.clear()
            await self.broadcast()
            try:
                await asyncio.wait_for(self.ev_finalist.wait(), timeout=SEK_BIRANJE_FINALISTE)
            except asyncio.TimeoutError:
                pass
            izbor = self.finalist_bira if self.finalist_bira in self.red else random.choice(self.red)
            self.finalisti = [izbor]
        for p in svi:
            p.finalist = (p.token in self.finalisti)
        if self.svi_uhvaceni:
            # svi uhvaćeni: banka = zbroj svih uloga (iznosa za koje su igrali),
            # a eventualni dobitak se dijeli na 4 jednaka dijela
            self.banka = sum(p.ulog for p in svi)
            self.po_osobi = int(self.banka // 4)
        else:
            self.banka = sum(p.ulog for p in svi if p.finalist)
            self.po_osobi = int(self.banka // max(1, len(self.finalisti)))
        await self.broadcast()
        await asyncio.sleep(SEK_PRIJED_FINALA)

    async def odaberi_finalistu(self, token):
        if self.faza != "final_priprema" or not self.svi_uhvaceni:
            return
        if token not in self.red:
            return
        self.finalist_bira = token
        self.ev_finalist.set()

    # ---------------- 4a) završna potjera — ekipa ----------------
    async def _final_ekipa(self):
        sek = TEMPA[self.postavke["tempo"]]["finale"]
        self.faza = "final_ekipa"
        self.fin_tocnih = 0
        self.fin_redni = 0
        self.fin_zadnji = None
        self.fin_odgovor = None
        self.fin_odgovor_ime = ""
        self.fin_koraci = len(self.finalisti)
        self.fin_pitanje = self._izaberi_pitanje()
        self.fin_ekipa_deadline = time.time() + sek
        await self.broadcast()

        while True:
            preostalo = self.fin_ekipa_deadline - time.time()
            if preostalo <= 0:
                break
            await asyncio.sleep(min(0.06, preostalo))
            if self.fin_odgovor is None:
                continue
            odg = self.fin_odgovor
            ime = self.fin_odgovor_ime
            self.fin_odgovor = None
            a_idx = self.fin_pitanje["a_index"]
            tocno = (odg == a_idx)
            if tocno:
                self.fin_tocnih += 1
            self.fin_zadnji = {"tocno": tocno, "tocan": a_idx, "odabrano": odg, "ime": ime}
            self.fin_redni += 1
            if time.time() >= self.fin_ekipa_deadline:
                break
            self.fin_pitanje = self._izaberi_pitanje()
            await self.broadcast()

        self.fin_koraci = len(self.finalisti) + self.fin_tocnih
        await self.broadcast()

    # ---------------- 4b) završna potjera — lovac ----------------
    async def _final_lovac(self):
        sek = TEMPA[self.postavke["tempo"]]["finale"]
        tez = FIN_TEZINE[self.postavke["tezina"]]
        self.faza = "final_lovac"
        self.fin_lovac_poz = 0
        self.fin_lovac_deadline = time.time() + sek
        self.fin_potfaza = "pitanje"
        self.fin_rezultat = None
        self.fin_redni_lovac = 0
        ishod = None

        while ishod is None and time.time() < self.fin_lovac_deadline:
            self.fin_redni_lovac += 1
            self.fin_lovac_pit = self._izaberi_pitanje()
            self.fin_lovac_odg = None
            self.fin_potfaza = "pitanje"
            self.fin_rezultat = None
            self.fin_push_odg = None
            ai_vrijeme = None
            ai_opcija = None
            if self.lovac_ai:
                ai_vrijeme = time.time() + random.uniform(*tez["od"])
                if random.random() < tez["p"]:
                    ai_opcija = self.fin_lovac_pit["a_index"]
                else:
                    ai_opcija = random.choice([i for i in range(N_OPCIJA)
                                               if i != self.fin_lovac_pit["a_index"]])
            await self.broadcast()

            # čekamo lovčev odgovor (ili istek vremena)
            while self.fin_lovac_odg is None and time.time() < self.fin_lovac_deadline:
                await asyncio.sleep(0.05)
                if self.lovac_ai and self.fin_lovac_odg is None and time.time() >= ai_vrijeme:
                    self.fin_lovac_odg = ai_opcija
            if self.fin_lovac_odg is None:
                break
            a_idx = self.fin_lovac_pit["a_index"]

            if self.fin_lovac_odg == a_idx:
                # lovac točan -> +1 korak
                self.fin_lovac_poz += 1
                self.fin_rezultat = {"tocan": a_idx, "lovac_odg": self.fin_lovac_odg,
                                     "tocno": True, "push": None}
                self.fin_potfaza = "otkrivanje"
                await self.broadcast()
                if self.fin_lovac_poz >= self.fin_koraci:
                    ishod = "lovac"
                    break
                await asyncio.sleep(min(SEK_REVEAL_LOVAC, max(0.0, self.fin_lovac_deadline - time.time())))
            else:
                # lovac netočan -> ekipa ima 5 s za odgovor na isto pitanje (pushback);
                # po pravilima showa sat se zaustavlja dok traje pushback
                t_push = time.time()
                self.fin_push_odg = None
                self.fin_push_ime = ""
                self.fin_push_deadline = t_push + SEK_PUSHBACK
                self.fin_potfaza = "pushback"
                await self.broadcast()
                while self.fin_push_odg is None and time.time() < self.fin_push_deadline:
                    await asyncio.sleep(0.05)
                push_tocno = (self.fin_push_odg is not None and self.fin_push_odg == a_idx)
                if push_tocno:
                    self.fin_lovac_poz = max(0, self.fin_lovac_poz - 1)
                self.fin_rezultat = {"tocan": a_idx, "lovac_odg": self.fin_lovac_odg, "tocno": False,
                                     "push": {"odg": self.fin_push_odg, "ime": self.fin_push_ime,
                                              "tocno": push_tocno}}
                self.fin_potfaza = "otkrivanje"
                await self.broadcast()
                self.fin_lovac_deadline += time.time() - t_push    # sat je stajao
                await asyncio.sleep(min(SEK_REVEAL_PUSH, max(0.0, self.fin_lovac_deadline - time.time())))

        if self.fin_lovac_poz >= self.fin_koraci:
            ishod = "lovac"
        elif ishod is None:
            ishod = "ekipa"
        self.pobjednik = ishod
        self.faza = "kraj"
        await self.broadcast()

    # ============================================================
    #  ODGOVORI / PORUKE
    # ============================================================
    async def postavi_odgovor(self, igrac, opcija):
        try:
            opcija = int(opcija)
        except Exception:
            return
        f = self.faza
        if f == "pojed_pitanja":
            if igrac.token != self.aktivni or self.pojed_odgovor is not None:
                return
            if opcija != -1 and not (0 <= opcija < N_OPCIJA):
                return
            if time.time() >= self.pojed_deadline:
                return
            self.pojed_odgovor = opcija
            return
        if f == "ploca":
            if not (0 <= opcija < N_OPCIJA) or self.ploca_potfaza != "pitanja":
                return
            if igrac.token == self.aktivni:
                if self.ploca_igrac_odg is None:
                    self.ploca_igrac_odg = opcija
            elif igrac.uloga == "lovac" and not self.lovac_ai and self.ploca_lovac_odg is None:
                self.ploca_lovac_odg = opcija
            return
        if f == "final_ekipa":
            if not (0 <= opcija < N_OPCIJA):
                return
            if igrac.token in self.finalisti and self.fin_odgovor is None \
                    and time.time() < self.fin_ekipa_deadline:
                self.fin_odgovor = opcija
                self.fin_odgovor_ime = igrac.ime
            return
        if f == "final_lovac":
            if not (0 <= opcija < N_OPCIJA):
                return
            if igrac.token in self.finalisti and self.fin_potfaza == "pushback" \
                    and self.fin_push_odg is None and time.time() < self.fin_push_deadline:
                self.fin_push_odg = opcija
                self.fin_push_ime = igrac.ime
            elif igrac.uloga == "lovac" and self.fin_potfaza == "pitanje" \
                    and self.fin_lovac_odg is None:
                self.fin_lovac_odg = opcija
            return

    async def postavi_ponudu(self, igrac, izbor):
        if self.faza != "pojed_ponuda" or igrac.token != self.aktivni or igrac.ponuda is not None:
            return
        if izbor not in ("niza", "srednja", "visa"):
            return
        igrac.ponuda = izbor
        await self.broadcast()

    # ---------------- pridruživanje ----------------
    async def pridruzi(self, ws, data):
        kod = str(data.get("kod", "")).strip().upper()
        if kod != self.kod:
            await ws.send_str(json.dumps({"tip": "greska", "poruka": "Pogrešan kod sobe. Kod je na TV ekranu."}))
            return None
        ime = str(data.get("ime", "")).strip()[:20] or "Igrač"
        uloga = "lovac" if data.get("uloga") == "lovac" else "igrac"
        token = str(data.get("token", "")).strip() or "t" + os.urandom(6).hex()

        postojeci = self.igraci.get(token)
        if postojeci is not None:
            if self.faza == "lobby" and postojeci.uloga != uloga:
                if uloga == "lovac":
                    drugi_lovac = self._lovac()
                    if drugi_lovac is not None and drugi_lovac is not postojeci:
                        await ws.send_str(json.dumps({"tip": "greska", "poruka": "Lovac je već odabran."}))
                        return None
                elif len(self._natjecatelji()) >= MAX_IGRACA:
                    await ws.send_str(json.dumps({"tip": "greska", "poruka": f"Najviše {MAX_IGRACA} natjecatelja."}))
                    return None
                postojeci.uloga = uloga
            postojeci.ime = ime
            postojeci.ws = ws
            igrac = postojeci
        else:
            if self.faza != "lobby":
                await ws.send_str(json.dumps({"tip": "greska", "poruka": "Igra je već počela — pridruži se možeš nakon što završi ili u novoj igri."}))
                return None
            if uloga == "lovac" and self._lovac() is not None:
                await ws.send_str(json.dumps({"tip": "greska", "poruka": "Lovac je već odabran."}))
                return None
            if uloga == "igrac" and len(self._natjecatelji()) >= MAX_IGRACA:
                await ws.send_str(json.dumps({"tip": "greska", "poruka": f"Najviše {MAX_IGRACA} natjecatelja."}))
                return None
            igrac = Igrac(token, ime, uloga, ws)
            self.igraci[token] = igrac
        await ws.send_str(json.dumps({"tip": "ja", "id": token}))
        await self.broadcast()
        return igrac


# ----------------------------------------------------------------------------
# HTTP / WS
# ----------------------------------------------------------------------------

def napravi_app(igra):
    routes = web.RouteTableDef()

    @routes.get("/")
    async def index(request):
        return web.FileResponse(STATIC / "index.html")

    @routes.get("/tv")
    async def tv(request):
        return web.FileResponse(STATIC / "tv.html")

    @routes.get("/igrac")
    async def igrac(request):
        return web.FileResponse(STATIC / "igrac.html")

    @routes.get("/sw.js")
    async def sw(request):
        return web.FileResponse(STATIC / "sw.js", headers={"Content-Type": "application/javascript"})

    @routes.get("/qr.png")
    async def qr_png(request):
        try:
            import qrcode
        except Exception:
            raise web.HTTPNotFound()
        url = igra.url_igrac or f"http://{lan_ip()}:{PORT}/igrac"
        img = qrcode.make(url)
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        return web.Response(body=buf.getvalue(), content_type="image/png")

    @routes.get("/ws")
    async def ws_handler(request):
        ws = web.WebSocketResponse(heartbeat=30)
        await ws.prepare(request)
        je_tv = False
        igrac = None
        try:
            async for msg in ws:
                if msg.type != WSMsgType.TEXT:
                    continue
                try:
                    data = json.loads(msg.data)
                except Exception:
                    continue
                tip = data.get("tip")
                if tip == "tv_hello":
                    je_tv = True
                    igra.tv = ws
                    await ws.send_str(json.dumps(igra.snap(), ensure_ascii=False))
                elif tip == "pridruzi":
                    igrac = await igra.pridruzi(ws, data)
                elif tip == "odgovor" and igrac is not None:
                    await igra.postavi_odgovor(igrac, data.get("opcija"))
                elif tip == "ponuda" and igrac is not None:
                    await igra.postavi_ponudu(igrac, data.get("izbor"))
                elif tip == "pocni" and je_tv:
                    await igra.pocni_igru(data.get("postavke") or {})
                elif tip == "nova_igra" and je_tv:
                    await igra.nova_igra()
                elif tip == "odaberi_finalistu" and je_tv:
                    await igra.odaberi_finalistu(data.get("token"))
                elif tip == "ping":
                    await ws.send_str(json.dumps({"tip": "pong"}))
        finally:
            if je_tv and igra.tv is ws:
                igra.tv = None
            if igrac is not None and igrac.ws is ws:
                igrac.ws = None
                await igra.broadcast()
        return ws

    app = web.Application()
    app.add_routes(routes)
    app.router.add_static("/static", STATIC)

    async def _zapamti_loop(app_):
        igra.loop = asyncio.get_running_loop()

    app.on_startup.append(_zapamti_loop)
    return app


igra = None


def nadji_cloudflared():
    """Nađe cloudflared i kad nije (još) u PATH-u trenutne ljuske (npr. svježe instaliran)."""
    exe = shutil.which("cloudflared")
    if exe:
        return exe
    kandidati = [r"C:\Program Files (x86)\cloudflared\cloudflared.exe",
                 r"C:\Program Files\cloudflared\cloudflared.exe"]
    for k in ("PROGRAMFILES(X86)", "PROGRAMFILES", "LOCALAPPDATA"):
        b = os.environ.get(k)
        if not b:
            continue
        kandidati += [os.path.join(b, "cloudflared", "cloudflared.exe"),
                      os.path.join(b, "cloudflared", "cloudflared"),
                      os.path.join(b, "Microsoft", "WinGet", "Links", "cloudflared.exe")]
    kandidati += ["/usr/local/bin/cloudflared", "/usr/bin/cloudflared", "/opt/homebrew/bin/cloudflared"]
    for c in kandidati:
        if os.path.isfile(c):
            return c
    return None


def pokreni_tunel(port):
    """Opcionalno (POTJERA_TUNEL=1): pokrene Cloudflare quick tunnel prema lokalnom serveru
    i preusmjeri url_igrac (QR + poveznica na TV-u) na javni https link — tako prijatelji
    mogu igrati preko interneta iz svog preglednika (web), bez podešavanja routera."""
    if os.environ.get("POTJERA_TUNEL", "").strip().lower() not in ("1", "true", "da", "yes"):
        return None
    exe = nadji_cloudflared()
    if not exe:
        print("  ⚠️  POTJERA_TUNEL je uključen, ali 'cloudflared' nije nađen u PATH-u.")
        print("     Preuzmi ga s https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/")
        return None
    try:
        p = subprocess.Popen([exe, "tunnel", "--url", f"http://127.0.0.1:{port}", "--no-autoupdate"],
                             stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                             encoding="utf-8", errors="replace")
    except Exception as e:
        print("  ⚠️  Tunel se nije mogao pokrenuti:", e)
        return None

    def citaj():
        try:
            for ln in p.stdout:
                m = re.search(r"https://[a-z0-9-]+\.trycloudflare\.com", ln or "")
                if m and igra is not None:
                    javni = m.group(0)
                    igra.url_igrac = javni + "/igrac?kod=" + igra.kod
                    print("=" * 62)
                    print("  🌍  JAVNI LINK (preko interneta):", javni + "/tv")
                    print("  🌍  Mobiteli (web):                ", igra.url_igrac)
                    print("  (TV ekran/QR se sam osvježi na novu adresu)")
                    print("=" * 62)
                    sys.stdout.flush()
                    lp = getattr(igra, "loop", None)
                    if lp is not None and not lp.is_closed():
                        asyncio.run_coroutine_threadsafe(igra.broadcast(), lp)
                    break
        except Exception:
            pass

    threading.Thread(target=citaj, daemon=True).start()
    return p


def pokreni_udp_otkrivanje():
    """Mobitel u aplikaciji Potjera („Pridruži se igri") traži igre na portu 8095 (UDP broadcast):
    na POTJERA_PRONADI odgovaramo POTJERA|<port>|<kod sobe>."""
    import socket

    def petlja():
        try:
            s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            try:
                s.setsockopt(socket.SOL_SOCKET, getattr(socket, "SO_BROADCAST", 0), 1)
            except Exception:
                pass
            s.bind(("0.0.0.0", 8095))
            while True:
                pod, adr = s.recvfrom(512)
                if pod.strip() == b"POTJERA_PRONADI":
                    odg = f"POTJERA|{PORT}|{igra.kod}".encode("utf-8")
                    try:
                        s.sendto(odg, adr)
                    except Exception:
                        pass
        except Exception as e:
            print("[UDP otkrivanje] nije aktivno:", repr(e))

    threading.Thread(target=petlja, daemon=True).start()


def main():
    global igra
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass
    pitanja = ucitaj_pitanja()
    ip = lan_ip()
    url_igrac = f"http://{ip}:{PORT}/igrac"
    igra = Igra(pitanja, url_igrac=url_igrac)
    print("=" * 62)
    print("  🔥  POTJERA — kviz za TV i mobitele")
    print("=" * 62)
    print(f"  📺  TV / ekran :  http://{ip}:{PORT}/tv")
    print(f"  📱  Mobiteli   :  http://{ip}:{PORT}/igrac")
    print(f"  🔑  Kod sobe   :  {igra.kod}")
    print("-" * 62)
    print("  Svi uređaji moraju biti na istoj Wi-Fi mreži.")
    print("  Ako Windows pita za dopuštenje vatrozida — klikni Dopusti.")
    print("  Za kraj: Ctrl+C")
    print("=" * 62)
    print("  🌍  Za igru preko interneta: postavi POTJERA_TUNEL=1 (treba cloudflared)\n      ili proslijedi port 8080 na routeru.")
    print("=" * 62)
    pokreni_udp_otkrivanje()
    pokreni_tunel(PORT)
    app = napravi_app(igra)
    web.run_app(app, host="0.0.0.0", port=PORT, print=None)


if __name__ == "__main__":
    main()
