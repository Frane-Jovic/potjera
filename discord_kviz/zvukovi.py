"""Kratki zvukovi kviza za glasovni kanal, sintetizirani u kodu (bez datoteka i bez ffmpega)."""
import array
import io
import math
import sys

import discord

FS = 48000  # Discord PCM: 48 kHz, 16-bit, stereo

# (frekvencija Hz, početak s, trajanje s, glasnoća)
ZVUKOVI = {
    "pitanje": [(660, 0.0, .09, .5), (990, .08, .14, .45)],
    "tocno": [(660, 0.0, .12, .6), (880, .1, .12, .6), (1320, .2, .3, .5)],
    "netocno": [(220, 0.0, .16, .7), (147, .15, .36, .7)],
    "pobjeda": [(523, 0.0, .14, .45), (523, .16, .14, .45), (523, .32, .14, .45),
                (698, .48, .4, .5), (659, .9, .16, .45), (784, 1.08, .8, .4), (1047, 1.08, .8, .35)],
}


def pcm(ime):
    tonovi = ZVUKOVI[ime]
    zbroj = [0.0] * (int(max(od + t for _, od, t, _ in tonovi) * FS) + 1)
    for hz, od, traje, jacina in tonovi:
        start = int(od * FS)
        for i in range(int(traje * FS)):
            if start + i >= len(zbroj):
                break
            x = i / FS
            ovojnica = min(1.0, x / 0.012) * math.exp(-4.0 * x / traje)
            zbroj[start + i] += jacina * ovojnica * math.sin(2 * math.pi * hz * x)
    mono = [int(max(-1.0, min(1.0, v / 1.3)) * 16000) for v in zbroj]
    stereo = array.array("h", (v for uzorak in mono for v in (uzorak, uzorak)))
    if sys.byteorder == "big":
        stereo.byteswap()
    return stereo.tobytes()


def sviraj(guild, ime):
    """Pusti zvuk ako je bot u glasovnom kanalu. Vraća trajanje u sekundama (0 ako ne svira)."""
    vc = getattr(guild, "voice_client", None) if guild is not None else None
    if vc is None or not vc.is_connected() or vc.is_playing():
        return 0
    try:
        podaci = pcm(ime)
        vc.play(discord.PCMAudio(io.BytesIO(podaci)))
        return len(podaci) / (FS * 4)
    except Exception as e:
        print(f"[zvuk] {e!r}", flush=True)
        return 0
