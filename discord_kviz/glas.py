# -*- coding: utf-8 -*-
"""
Glasovno prepoznavanje odgovora za Discord kviz "Hrvatska potjera".

Sluša govor u glasovnom kanalu (discord-ext-voice-recv), dijeli ga na
izgovore pomoću jednostavnog VAD-a (energija signala) i lokalnim
faster-whisper modelom prepoznaje što je igrač rekao:

    "A", "B", "C", "D"          -> slovo
    "be", "ce", "de"            -> slovo (hrvatski nazivi slova)
    "bi", "si", "di", "ej" ...  -> slovo (engleski nazivi)
    "jedan", "dva", "tri", "4"  -> broj opcije
    "Francuska", "Njemačka" ... -> cijeli odgovor (opcionalno)

Sve radi lokalno (bez interneta nakon prvog preuzimanja modela).
"""

from __future__ import annotations

import asyncio
import os
import re
import threading
import time
import unicodedata
from concurrent.futures import ThreadPoolExecutor
from difflib import SequenceMatcher

try:
    import numpy as np
except Exception:  # pragma: no cover
    np = None

try:
    from discord.ext import voice_recv
except Exception:  # pragma: no cover
    voice_recv = None


# ----------------------------------------------------------------------------
# parametri (mogu se podesiti varijablama okoline)
# ----------------------------------------------------------------------------

CILJ_SR = 16000                         # Hz, ulaz u Whisper
MODEL_IME = os.environ.get("KVIZ_WHISPER_MODEL", "small")   # tiny | base | small | medium
PROMPT = os.environ.get("KVIZ_GLAS_PROMPT", "").strip() or None

PRAG_RMS = float(os.environ.get("KVIZ_PRAG_RMS", "0.018"))  # pragma šuma (0..1)
MIN_TRAJANJE = 0.15                     # s, najkraći izgovor koji prepoznajemo
MAX_TRAJANJE = 3.5                      # s, predugi izgovor se reže
TIŠINA_KRAJ = 0.55                      # s tišine -> kraj izgovora

MIN_BYTA = int(48000 * 2 * 2 * MIN_TRAJANJE)   # 48 kHz stereo s16 -> bajtovi
PRE_ROLL = 0.25                        # s zvuka prije detekcije govora (da se ne odsijeće početak slova)
PRE_BYTES = int(48000 * 2 * 2 * PRE_ROLL)


# ----------------------------------------------------------------------------
# dostupnost
# ----------------------------------------------------------------------------

def dostupno():
    """Vraća (bool, poruka) - je li glasovno prepoznavanje spremno."""
    if voice_recv is None:
        return False, "nedostaje discord-ext-voice-recv (pip install discord-ext-voice-recv)"
    if np is None:
        return False, "nedostaje numpy (pip install numpy)"
    try:
        import faster_whisper  # noqa: F401
    except Exception:
        return False, "nedostaje faster-whisper (pip install faster-whisper)"
    return True, "OK"


# ----------------------------------------------------------------------------
# pretvorba zvuka
# ----------------------------------------------------------------------------

def pcm_u_mono_16k(pcm: bytes):
    """Discordov PCM (48 kHz, stereo, s16le) -> mono float32 na 16 kHz."""
    if np is None or not pcm:
        return np.zeros(0, dtype=np.float32) if np is not None else None
    try:
        ulaz = np.frombuffer(pcm, dtype=np.int16)
    except Exception:
        return np.zeros(0, dtype=np.float32)
    if ulaz.size % 2:
        ulaz = ulaz[:-1]
    if ulaz.size < 6:
        return np.zeros(0, dtype=np.float32)
    mono = ulaz.reshape(-1, 2).astype(np.float32).mean(axis=1)
    # dekcija 3x (48 kHz -> 16 kHz) uz jednostavan low-pass (prosjek 3 uzorka)
    n = (mono.size // 3) * 3
    mono = mono[:n].reshape(-1, 3).mean(axis=1)
    return (mono / 32768.0).astype(np.float32)


# ----------------------------------------------------------------------------
# pretvorba teksta u slovo / opciju
# ----------------------------------------------------------------------------

_ZAMJENA = str.maketrans({
    "č": "c", "ć": "c", "š": "s", "ž": "z", "đ": "d",
    "Č": "c", "Ć": "c", "Š": "s", "Ž": "z", "Đ": "d",
})


def _norm(tekst: str) -> str:
    if not tekst:
        return ""
    t = tekst.translate(_ZAMJENA)
    t = unicodedata.normalize("NFKD", t).encode("ascii", "ignore").decode("ascii")
    t = t.lower()
    t = re.sub(r"[^a-z0-9\s]", " ", t)
    return " ".join(t.split())


# što Whisper može vratiti za pojedino slovo / broj
MAPA_SLOVA = {
    # slovo A
    "a": 0, "ah": 0, "aah": 0, "ej": 0, "aj": 0, "hej": 0, "hey": 0, "ejh": 0,
    # slovo B
    "b": 1, "be": 1, "bi": 1, "bje": 1, "bee": 1, "bej": 1,
    # slovo C
    "c": 2, "ce": 2, "se": 2, "si": 2, "ci": 2, "tse": 2, "cee": 2, "sej": 2, "cej": 2,
    # slovo D
    "d": 3, "de": 3, "di": 3, "te": 3, "dee": 3, "dej": 3,
    # brojevi / redni brojevi
    "1": 0, "jedan": 0, "jedna": 0, "jedno": 0, "prva": 0, "prvi": 0, "prvo": 0,
    "2": 1, "dva": 1, "dve": 1, "druga": 1, "drugi": 1, "drugo": 1,
    "3": 2, "tri": 2, "treca": 2, "treci": 2, "trece": 2,
    "4": 3, "cetiri": 3, "cetvrta": 3, "cetvrti": 3, "cetvrto": 3,
}


def slovo_iz_teksta(tekst: str):
    """Vraća indeks opcije (0-3) ako je izgovoreno slovo/broj, inače None."""
    n = _norm(tekst)
    if not n:
        return None
    if n in MAPA_SLOVA:
        return MAPA_SLOVA[n]
    delovi = n.split()
    kandidati = {MAPA_SLOVA[d] for d in delovi if d in MAPA_SLOVA}
    if len(kandidati) == 1:
        return next(iter(kandidati))
    return None


def opcija_iz_teksta(tekst: str, opcije):
    """Ako je igrač izgovorio cijeli odgovor, pronađi najsličniju opciju."""
    n = _norm(tekst)
    if len(n) < 3:
        return None
    najbolji, idx = 0.0, None
    drugi = 0.0
    for i, opc in enumerate(opcije):
        r = SequenceMatcher(None, n, _norm(opc)).ratio()
        if r > najbolji:
            drugi = najbolji
            najbolji, idx = r, i
        elif r > drugi:
            drugi = r
    if idx is not None and najbolji >= 0.80 and (najbolji - drugi) >= 0.08:
        return idx
    return None


# ----------------------------------------------------------------------------
# prepoznavač (faster-whisper)
# ----------------------------------------------------------------------------

class Prepoznavac:
    def __init__(self, model_ime=None):
        self.model_ime = model_ime or MODEL_IME
        self._model = None
        self._lock = threading.Lock()

    def ucitaj(self):
        if self._model is not None:
            return self._model
        with self._lock:
            if self._model is None:
                from faster_whisper import WhisperModel
                ime = self.model_ime
                if ime not in ("tiny", "base", "small", "medium", "large-v3"):
                    ime = "small"
                print(f"[glas] Učitavam Whisper model '{ime}' (prvi put se preuzima)...", flush=True)
                self._model = WhisperModel(ime, device="cpu", compute_type="int8")
                print("[glas] Whisper model spreman.", flush=True)
        return self._model

    def prepoznaj_audio(self, audio):
        """audio: np.float32 mono 16 kHz -> prepoznati tekst."""
        audio = np.asarray(audio, dtype=np.float32)
        if audio.size < int(CILJ_SR * 0.10):
            return ""
        model = self.ucitaj()
        with self._lock:
            segmenti, _ = model.transcribe(
                audio,
                language="hr",
                beam_size=1,
                best_of=1,
                temperature=0.0,
                condition_on_previous_text=False,
                vad_filter=False,
                without_timestamps=True,
                initial_prompt=PROMPT,
            )
            tekst = " ".join(s.text for s in segmenti).strip()
        return tekst

    def prepoznaj_pcm48(self, pcm: bytes) -> str:
        return self.prepoznaj_audio(pcm_u_mono_16k(pcm))


_PREPOZNAVAC = None


def dohvati_prepoznavac():
    global _PREPOZNAVAC
    if _PREPOZNAVAC is None:
        _PREPOZNAVAC = Prepoznavac()
    return _PREPOZNAVAC


# ----------------------------------------------------------------------------
# sink za discord-ext-voice-recv
# ----------------------------------------------------------------------------

if voice_recv is not None:

    class SinkSlova(voice_recv.AudioSink):
        """Sluša govor svih članova, dijeli ga na izgovore i prepoznaje ih."""

        def __init__(self, loop, prepoznavac, na_tekst):
            super().__init__()
            self.loop = loop
            self.prepoznavac = prepoznavac
            self.na_tekst = na_tekst          # async callback(user, tekst)
            self._stanja = {}
            self._pool = ThreadPoolExecutor(max_workers=1, thread_name_prefix="whisper")
            self._zatvoreno = False

        def wants_opus(self) -> bool:
            return False

        def cleanup(self):
            self._zatvoreno = True
            try:
                self._pool.shutdown(wait=False, cancel_futures=True)
            except Exception:
                pass
            self._stanja.clear()

        def write(self, user, data):
            if self._zatvoreno or user is None or getattr(user, "bot", False):
                return
            pcm = getattr(data, "pcm", None)
            if not pcm:
                return
            x = pcm_u_mono_16k(pcm)
            if x.size == 0:
                return
            rms = float(np.sqrt(np.mean(x * x)))
            trajanje = x.size / CILJ_SR
            sada = time.monotonic()
            st = self._stanja.get(user.id)
            if st is None:
                st = {"buf": bytearray(), "pre": bytearray(), "govori": False, "tišina": 0.0, "pocetak": 0.0}
                self._stanja[user.id] = st

            if rms >= PRAG_RMS:
                if not st["govori"]:
                    st["govori"] = True
                    st["buf"] = bytearray(st["pre"])   # pre-roll: ne odsijecaj početak slova
                    st["pre"].clear()
                    st["pocetak"] = sada
                st["buf"].extend(pcm)
                st["tišina"] = 0.0
                if sada - st["pocetak"] >= MAX_TRAJANJE:
                    self._zavrsi(user, st)
            elif st["govori"]:
                st["buf"].extend(pcm)
                st["tišina"] += trajanje
                if st["tišina"] >= TIŠINA_KRAJ:
                    self._zavrsi(user, st)
            else:
                # tišina: drži zadnjih PRE_ROLL sekundi kao pripremu
                st["pre"].extend(pcm)
                if len(st["pre"]) > PRE_BYTES:
                    del st["pre"][:len(st["pre"]) - PRE_BYTES]

        def _zavrsi(self, user, st):
            buf = bytes(st["buf"])
            st["buf"].clear()
            st["pre"].clear()
            st["govori"] = False
            st["tišina"] = 0.0
            if len(buf) < MIN_BYTA or self._zatvoreno:
                return
            self._pool.submit(self._obradi, user, buf)

        def _obradi(self, user, pcm):
            try:
                tekst = self.prepoznavac.prepoznaj_pcm48(pcm)
            except Exception as e:
                print("[glas] greška prepoznavanja:", repr(e), flush=True)
                return
            if not tekst or self._zatvoreno:
                return
            try:
                asyncio.run_coroutine_threadsafe(self.na_tekst(user, tekst), self.loop)
            except Exception as e:
                print("[glas] greška slanja teksta:", repr(e), flush=True)
