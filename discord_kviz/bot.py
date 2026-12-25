#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
HRVATSKA POTJERA — Discord kviz bot
====================================
Voditelj čita pitanja naglas (u glasovnom kanalu) ili s ekrana, a igrači
odgovaraju u tekstualni kanal (slovo A / B / C / D, broj 1–4 ili prepisani
odgovor) ili GLASOM u glasovnom kanalu (bot sluša i prepoznaje govor).

Pokretanje:
    pip install -r requirements.txt
    python bot.py

Token bota se čita iz datoteke token.txt (u istoj mapi) ili iz varijable
okoline DISCORD_TOKEN.

Naredbe (prefix "!"):
    !kviz                       — pomoć
    !kviz start [broj] [sek]    — pokreće kviz (npr. !kviz start 10 20)
    !kviz glas                  — uključi/isključi glasovno odgovaranje
    !kviz stop                  — zaustavlja kviz (voditelj)
    !kviz preskoci              — preskače trenutno pitanje (voditelj)
    !kviz rezultati             — trenutni poredak
    !kviz reset                 — vraća sva pitanja u bazen
"""

import asyncio
import json
import os
import random
from collections import defaultdict
from pathlib import Path

import discord
from discord.ext import commands

import zvukovi

try:
    from discord.ext import voice_recv
except Exception:  # pragma: no cover
    voice_recv = None

try:
    import glas as glas_mod
    GLAS_OK, GLAS_PORUKA = glas_mod.dostupno()
except Exception as _e:  # pragma: no cover
    glas_mod = None
    GLAS_OK, GLAS_PORUKA = False, f"glas.py nije dostupan ({_e})"

BASE = Path(__file__).resolve().parent
DATA_FILE = BASE / "kviz_podaci.json"
USED_FILE = BASE / "kviz_iskoristeno.json"
TOKEN_FILE = BASE / "token.txt"

PREFIX = "!"
LETTERS = ["A", "B", "C", "D"]
DEFAULT_QUESTIONS = 10
DEFAULT_SECONDS = 20
BONUS_WINDOW = 5          # sekundi nakon prvog točnog odgovora
PAUSE_BETWEEN = 4         # stanka između pitanja


# ----------------------------------------------------------------------------
# podaci
# ----------------------------------------------------------------------------

def load_questions():
    with open(DATA_FILE, encoding="utf-8") as f:
        return json.load(f)


def load_used():
    if USED_FILE.exists():
        try:
            return set(json.loads(USED_FILE.read_text(encoding="utf-8")))
        except Exception:
            return set()
    return set()


def save_used(used):
    try:
        USED_FILE.write_text(json.dumps(sorted(used)), encoding="utf-8")
    except Exception as e:
        print("[upozorenje] Ne mogu spremiti iskorištena pitanja:", e)


def load_token():
    tok = (os.environ.get("DISCORD_TOKEN") or "").strip()
    if tok:
        return tok
    if TOKEN_FILE.exists():
        for line in TOKEN_FILE.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("OVDJE"):
                continue
            return line
    return ""


QUESTIONS = load_questions()


# ----------------------------------------------------------------------------
# pomoćne funkcije
# ----------------------------------------------------------------------------

def bodovi(n):
    """Hrvatski plural: 1 bod, 2 boda, 5 bodova."""
    if n % 100 in (11, 12, 13, 14):
        return f"{n} bodova"
    d = n % 10
    if d == 1:
        return f"{n} bod"
    if d in (2, 3, 4):
        return f"{n} boda"
    return f"{n} bodova"


def points_for_place(place):
    """1. točan = 3 boda, 2. = 2 boda, ostali = 1 bod."""
    return {0: 3, 1: 2}.get(place, 1)


def parse_choice(text, options):
    """Pretvori poruku igrača u indeks opcije (0–3) ili None."""
    t = text.strip()
    if not t:
        return None
    t0 = t.rstrip(".!):")
    if len(t0) == 1:
        u = t0.upper()
        if u in LETTERS:
            return LETTERS.index(u)
        if t0 in "1234":
            return int(t0) - 1
    low = t.lower()
    for i, opt in enumerate(options):
        if low == opt.strip().lower():
            return i
    return None


def leaderboard_lines(score):
    if not score:
        return "— još nitko nema bodova —"
    items = sorted(score.items(), key=lambda kv: (-kv[1], kv[0]))
    medals = ["🥇", "🥈", "🥉"]
    lines = []
    for i, (uid, pts) in enumerate(items):
        m = medals[i] if i < len(medals) else f"{i + 1}."
        lines.append(f"{m} <@{uid}> — **{bodovi(pts)}**")
    return "\n".join(lines)


# ----------------------------------------------------------------------------
# embedi
# ----------------------------------------------------------------------------

def question_embed(index, total, cur):
    e = discord.Embed(
        title=f"❓ Pitanje {index}/{total}",
        description=cur.item["q"],
        color=0x3498DB,
    )
    for i, opt in enumerate(cur.options):
        e.add_field(name=LETTERS[i], value=opt, inline=False)
    e.set_footer(text=f"⏱️ {cur.seconds} s • Upiši A/B/C/D u chat ili izgovori naglas")
    return e


def reveal_embed(cur, game):
    idx = cur.answer_index
    correct = cur.options[idx]
    if cur.skipped:
        title, color = "⏭️ Pitanje preskočeno", 0x95A5A6
    elif cur.correct_order:
        title, color = "✅ Točan odgovor", 0x2ECC71
    else:
        title, color = "⏰ Vrijeme je isteklo — nitko nije odgovorio točno", 0xE74C3C
    e = discord.Embed(title=title, description=f"**{LETTERS[idx]}) {correct}**", color=color)
    if cur.correct_order and not cur.skipped:
        medals = ["🥇", "🥈", "🥉"]
        lines = []
        for place, uid in enumerate(cur.correct_order):
            m = medals[place] if place < len(medals) else "✅"
            lines.append(f"{m} <@{uid}> +{points_for_place(place)}")
        e.add_field(name="Točni odgovori (po brzini)", value="\n".join(lines), inline=False)
    e.add_field(name="📊 Poredak", value=leaderboard_lines(game.score), inline=False)
    return e


def final_embed(game):
    if game.score:
        items = sorted(game.score.items(), key=lambda kv: (-kv[1], kv[0]))
        medals = ["🥇", "🥈", "🥉"]
        lines = []
        for i, (uid, pts) in enumerate(items):
            m = medals[i] if i < len(medals) else f"{i + 1}."
            lines.append(f"{m} <@{uid}> — **{bodovi(pts)}**")
        title = f"🏆 Kviz završen! Pobjednik: <@{items[0][0]}>"
        desc = "\n".join(lines)
    else:
        title = "🏁 Kviz završen"
        desc = "Nitko nije osvojio bodove."
    e = discord.Embed(title=title, description=desc, color=0xF1C40F)
    e.set_footer(text=f"Pitanja: {game.index}/{game.total} • Voditelj: {game.host.display_name}")
    return e


def help_embed():
    e = discord.Embed(
        title="🎯 Hrvatska potjera — Discord kviz",
        description=(
            "Voditelj čita pitanje naglas (u glasovnom kanalu) ili s ekrana, a igrači "
            "odgovaraju u tekstualni kanal ili **glasom**.\n"
            "Odgovor upiši **slovom** (A, B, C ili D) ili **brojem** (1–4), može i prepisanim odgovorom — "
            "ili, kad je glasovno slušanje uključeno, jednostavno izgovori slovo naglas."
        ),
        color=0x9B59B6,
    )
    e.add_field(
        name="Naredbe",
        value=(
            f"`{PREFIX}kviz start [broj pitanja] [sekunde]` — pokreće kviz (npr. `{PREFIX}kviz start 10 20`)\n"
            f"`{PREFIX}kviz glas` — uključi/isključi glasovno odgovaranje (bot uđe u tvoj glasovni kanal)\n"
            f"`{PREFIX}kviz stop` — zaustavlja kviz (voditelj)\n"
            f"`{PREFIX}kviz preskoci` — preskače trenutno pitanje (voditelj)\n"
            f"`{PREFIX}kviz rezultati` — prikazuje poredak\n"
            f"`{PREFIX}kviz reset` — vraća sva pitanja u bazen\n"
            f"`{PREFIX}kviz` — ova pomoć"
        ),
        inline=False,
    )
    e.add_field(
        name="🎤 Glasovni odgovori",
        value=(
            "Uđi u glasovni kanal i napiši `!kviz glas` (ili samo `!kviz start` dok si u glasovnom kanalu) pa govori: "
            "**A**, **B**, **C**, **D** (ili „be, ce, de“, engleski „ej, bi, si, di“, brojevi „jedan–četiri“).\n"
            "Prepoznaje se i cijeli izgovoreni odgovor (npr. „Francuska“)."
        ),
        inline=False,
    )
    e.add_field(
        name="Bodovanje",
        value=(
            "🥇 1. točan odgovor: **3 boda**\n"
            "🥈 2. točan odgovor: **2 boda**\n"
            "🥉 3. i svaki daljnji točan: **1 bod**\n"
            f"Nakon prvog točnog odgovora ostali imaju još {BONUS_WINDOW} sekundi."
        ),
        inline=False,
    )
    e.set_footer(text=f"Ukupno pitanja u bazi: {len(QUESTIONS)} • Glas: {'dostupan ✅' if GLAS_OK else 'nedostupan ❌'}")
    return e


# ----------------------------------------------------------------------------
# stanje igre
# ----------------------------------------------------------------------------

class CurrentQuestion:
    def __init__(self, item, seconds):
        self.item = item
        self.options = list(item["opts"])
        random.shuffle(self.options)
        self.answer_index = self.options.index(item["a"])
        self.seconds = seconds
        self.finished = asyncio.Event()
        self.answers = {}          # user_id -> indeks odabrane opcije
        self.correct_order = []    # user_id u redoslijedu točnih odgovora
        self.bonus_started = False
        self.skipped = False


class Game:
    def __init__(self, channel, host, total, seconds, pool, used):
        self.channel = channel
        self.host = host
        self.total = total
        self.seconds = seconds
        self.pool = pool
        self.used = used
        self.score = defaultdict(int)
        self.index = 0
        self.current = None
        self.running = True
        self.task = None

    async def start(self):
        self.task = asyncio.create_task(self.run())

    async def run(self):
        try:
            while self.running and self.index < self.total and self.pool:
                self.index += 1
                item = self.pool.pop()
                cur = CurrentQuestion(item, self.seconds)
                self.current = cur
                await self.channel.send(embed=question_embed(self.index, self.total, cur))
                zvukovi.sviraj(getattr(self.channel, "guild", None), "pitanje")

                try:
                    await asyncio.wait_for(cur.finished.wait(), timeout=self.seconds)
                except asyncio.TimeoutError:
                    pass

                self.current = None

                if not cur.skipped:
                    for place, uid in enumerate(cur.correct_order):
                        self.score[uid] += points_for_place(place)

                await self.channel.send(embed=reveal_embed(cur, self))
                zvukovi.sviraj(getattr(self.channel, "guild", None), "tocno" if cur.correct_order else "netocno")

                self.used.add(item["id"])
                save_used(self.used)

                if self.running and self.index < self.total:
                    await asyncio.sleep(PAUSE_BETWEEN)
        finally:
            prirodan_kraj = self.running
            try:
                await self.channel.send(embed=final_embed(self))
            except Exception:
                pass
            try:
                if prirodan_kraj and self.score:
                    guild = getattr(self.channel, "guild", None)
                    await asyncio.sleep(1)  # pusti da završi zvuk zadnjeg odgovora
                    await asyncio.sleep(zvukovi.sviraj(guild, "pobjeda"))
            except Exception:
                pass
            self.running = False
            self.current = None
            if GAMES.get(self.channel.id) is self:
                del GAMES[self.channel.id]
            try:
                await prekini_glas(getattr(self.channel, "guild", None))
            except Exception:
                pass


GAMES = {}  # channel_id -> Game

# ----------------------------------------------------------------------------
# bot
# ----------------------------------------------------------------------------

intents = discord.Intents.default()
intents.message_content = True
bot = commands.Bot(command_prefix=PREFIX, intents=intents, help_command=None)


async def bonus_finish(cur):
    await asyncio.sleep(BONUS_WINDOW)
    cur.finished.set()


# ----------------------------------------------------------------------------
# odgovori (tekstualni i glasovni)
# ----------------------------------------------------------------------------

async def obradi_odgovor(g, user, idx, izvor="tekst", poruka=None):
    """Zabilježi odgovor igrača (tekstualni ili glasovni)."""
    cur = g.current
    if cur is None or cur.finished.is_set():
        return False
    uid = user.id
    if uid in cur.answers:
        return False
    cur.answers[uid] = idx
    tocno = (idx == cur.answer_index)
    if tocno:
        cur.correct_order.append(uid)
        if not cur.bonus_started:
            cur.bonus_started = True
            asyncio.create_task(bonus_finish(cur))
    if izvor == "glas":
        try:
            await g.channel.send(f"🎤 <@{uid}>: **{LETTERS[idx]}** {'✅' if tocno else '❌'}", delete_after=7)
        except Exception:
            pass
    elif poruka is not None:
        try:
            await poruka.add_reaction("✅" if tocno else "❌")
        except Exception:
            pass
    return True


async def prekini_glas(guild):
    """Prekini slušanje i odspoji bota iz glasovnog kanala."""
    vc = getattr(guild, "voice_client", None) if guild is not None else None
    if vc is None:
        return
    try:
        if getattr(vc, "is_listening", lambda: False)():
            vc.stop_listening()
    except Exception:
        pass
    try:
        await vc.disconnect(force=True)
    except Exception:
        pass


async def spoji_glas(ctx):
    """Spoji bota u glasovni kanal u kojem je autor. Vraća (ok, ime_kanala)."""
    if not GLAS_OK or voice_recv is None:
        await ctx.send(
            f"🔇 Glasovno odgovaranje nije dostupno: {GLAS_PORUKA}\n"
            "Pokreni `pip install -r requirements.txt` u mapi `discord_kviz` i ponovno pokreni bota."
        )
        return False, None
    vc = ctx.guild.voice_client
    if vc is not None:
        try:
            if vc.is_listening():
                return True, vc.channel.name
        except Exception:
            pass
        await prekini_glas(ctx.guild)
    voice = getattr(ctx.author, "voice", None)
    if not voice or voice.channel is None:
        await ctx.send("🔇 Uđi u glasovni kanal pa pokušaj ponovno.")
        return False, None
    kanal = voice.channel
    try:
        vc = await kanal.connect(cls=voice_recv.VoiceRecvClient)
    except Exception as e:
        await ctx.send(
            f"⚠️ Ne mogu se spojiti u glasovni kanal **{kanal.name}**: {e}\n"
            "Provjeri da bot ima dopuštenje **Connect** (i **View Channel**) za taj kanal."
        )
        return False, None
    loop = asyncio.get_running_loop()
    sink = glas_mod.SinkSlova(
        loop,
        glas_mod.dohvati_prepoznavac(),
        lambda user, tekst: obradi_glas_tekst(ctx.channel, user, tekst),
    )
    try:
        vc.listen(sink)
    except Exception as e:
        await ctx.send(f"⚠️ Slušanje nije moglo započeti: {e}")
        await prekini_glas(ctx.guild)
        return False, None
    return True, kanal.name


async def obradi_glas_tekst(channel, user, tekst):
    """Callback iz glasovnog sinka: prepoznati tekst -> odgovor ili proba."""
    if user is None:
        return
    ime = getattr(user, "display_name", str(user))
    print(f"[glas] {ime}: {tekst!r}", flush=True)
    g = GAMES.get(channel.id)
    if g is not None and g.current is not None and not g.current.finished.is_set():
        cur = g.current
        idx = glas_mod.slovo_iz_teksta(tekst)
        if idx is None:
            idx = glas_mod.opcija_iz_teksta(tekst, cur.options)
        if idx is None:
            return
        await obradi_odgovor(g, user, idx, izvor="glas")
    elif g is None:
        # nema kviza -> probni način: javi što je bot čuo
        idx = glas_mod.slovo_iz_teksta(tekst)
        proba = f" → prepoznato kao **{LETTERS[idx]}**" if idx is not None else " (nisam prepoznao slovo)"
        try:
            await channel.send(f"🎤 <@{user.id}>: »{tekst}«{proba}", delete_after=8)
        except Exception:
            pass


@bot.event
async def on_ready():
    print(f"Prijavljen kao {bot.user} (ID: {bot.user.id})")
    print(f"Učitano pitanja: {len(QUESTIONS)}")
    if GLAS_OK:
        print("[glas] Glasovno prepoznavanje je dostupno; Whisper model se učitava u pozadini...")
        try:
            asyncio.create_task(asyncio.to_thread(glas_mod.dohvati_prepoznavac().ucitaj))
        except Exception:
            pass
    else:
        print(f"[glas] Glasovno prepoznavanje nije dostupno: {GLAS_PORUKA}")
    try:
        await bot.change_presence(activity=discord.Game("Hrvatska potjera — !kviz"))
    except Exception:
        pass


@bot.event
async def on_message(message):
    if message.author.bot or message.guild is None:
        return

    if message.content.startswith(PREFIX):
        await bot.process_commands(message)
        return

    g = GAMES.get(message.channel.id)
    if not g or not g.current:
        return
    cur = g.current
    if cur.finished.is_set():
        return
    idx = parse_choice(message.content, cur.options)
    if idx is None:
        return
    await obradi_odgovor(g, message.author, idx, izvor="tekst", poruka=message)


@bot.group(name="kviz", invoke_without_command=True)
async def kviz(ctx):
    await ctx.send(embed=help_embed())


@kviz.command(name="start")
async def kviz_start(ctx, broj: int = DEFAULT_QUESTIONS, sekunde: int = DEFAULT_SECONDS):
    if ctx.channel.id in GAMES:
        await ctx.send(
            f"⚠️ Kviz je već u tijeku u ovom kanalu. Koristi `{PREFIX}kviz stop` ili `{PREFIX}kviz rezultati`."
        )
        return
    broj = max(1, min(broj, 100))
    sekunde = max(5, min(sekunde, 300))

    used = load_used()
    available = [q for q in QUESTIONS if q["id"] not in used]
    if len(available) < broj:
        used = set()
        available = list(QUESTIONS)
    random.shuffle(available)
    pool = available[:broj]

    g = Game(ctx.channel, ctx.author, broj, sekunde, pool, used)
    GAMES[ctx.channel.id] = g

    glas_redak = f"🎤 Za govorne odgovore uđi u glasovni kanal i napiši `{PREFIX}kviz glas`."
    voice = getattr(ctx.author, "voice", None)
    if voice and voice.channel is not None:
        ok, ime = await spoji_glas(ctx)
        if ok:
            glas_redak = f"🔊 **Govorni odgovori uključeni** (kanal: {ime}) — slobodno izgovori **A, B, C ili D** naglas!"

    await ctx.send(
        f"🎬 **Kviz počinje!** Voditelj: {ctx.author.mention}\n"
        f"📋 {broj} {'pitanje' if broj == 1 else 'pitanja'} • ⏱️ {sekunde} s po pitanju\n"
        f"Upute: voditelj čita pitanje, vi upišite **A / B / C / D** (ili 1–4) u chat ili izgovorite naglas. Sretno! 🍀\n"
        f"{glas_redak}"
    )
    await g.start()


@kviz.command(name="glas")
async def kviz_glas(ctx):
    """Uključi/isključi glasovno odgovaranje (bot uđe u tvoj glasovni kanal)."""
    if ctx.guild.voice_client is not None:
        await prekini_glas(ctx.guild)
        await ctx.send("🔇 Glasovno slušanje je isključeno.")
        return
    ok, ime = await spoji_glas(ctx)
    if ok:
        await ctx.send(
            f"🔊 Slušam u glasovnom kanalu **{ime}**!\n"
            "Kad je pitanje na ekranu, samo izgovori **A, B, C ili D** (ili „jedan, dva, tri, četiri“).\n"
            "Ako kviz još ne traje, probaj mikrofon: reci slovo pa ću ti javiti što sam čuo."
        )


@kviz.command(name="stop")
async def kviz_stop(ctx):
    g = GAMES.get(ctx.channel.id)
    if not g:
        await ctx.send("Nema aktivnog kviza u ovom kanalu.")
        return
    if ctx.author.id != g.host.id and not ctx.author.guild_permissions.manage_messages:
        await ctx.send("Samo voditelj može zaustaviti kviz.")
        return
    g.running = False
    if g.current:
        g.current.finished.set()
    await ctx.send("🛑 Zaustavljam kviz...")


@kviz.command(name="preskoci")
async def kviz_preskoci(ctx):
    g = GAMES.get(ctx.channel.id)
    if not g or not g.current:
        await ctx.send("Trenutno nema pitanja koje se može preskočiti.")
        return
    if ctx.author.id != g.host.id and not ctx.author.guild_permissions.manage_messages:
        await ctx.send("Samo voditelj može preskočiti pitanje.")
        return
    g.current.skipped = True
    g.current.finished.set()


@kviz.command(name="rezultati")
async def kviz_rezultati(ctx):
    g = GAMES.get(ctx.channel.id)
    if not g:
        await ctx.send("Nema aktivnog kviza u ovom kanalu.")
        return
    e = discord.Embed(
        title="📊 Trenutni poredak",
        description=leaderboard_lines(g.score),
        color=0x1ABC9C,
    )
    e.set_footer(text=f"Pitanje {g.index}/{g.total}")
    await ctx.send(embed=e)


@kviz.command(name="reset")
async def kviz_reset(ctx):
    save_used(set())
    await ctx.send(f"♻️ Bazen pitanja je vraćen — svih {len(QUESTIONS)} pitanja ponovno je dostupno.")


@bot.event
async def on_command_error(ctx, error):
    if isinstance(error, commands.BadArgument):
        await ctx.send(f"⚠️ Neispravan argument. Primjer: `{PREFIX}kviz start 10 20`")
    elif isinstance(error, commands.CommandNotFound):
        return
    else:
        print("[greška]", repr(error))


def main():
    token = load_token()
    if not token:
        print("GREŠKA: Nema tokena bota.")
        print("Upiši token u datoteku token.txt (u istoj mapi kao bot.py) ili postavi varijablu okoline DISCORD_TOKEN.")
        raise SystemExit(1)
    if not QUESTIONS:
        print("GREŠKA: kviz_podaci.json je prazan ili ne postoji.")
        raise SystemExit(1)
    try:
        bot.run(token)
    except discord.LoginFailure:
        print("GREŠKA: Discord je odbio token. Provjeri da si u token.txt zalijepio točan token bota (Bot -> Reset Token -> Copy).")
        raise SystemExit(1)
    except discord.PrivilegedIntentsRequired:
        print("GREŠKA: Uključi MESSAGE CONTENT INTENT na Developer Portalu (Bot -> Privileged Gateway Intents) pa pokreni ponovno.")
        raise SystemExit(1)


if __name__ == "__main__":
    main()
