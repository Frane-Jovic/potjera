/* Potjera — zvukovi (WebAudio, sintetizirani u kodu) i animacije. */
(function () {
  "use strict";
  var ctx = null, izlaz = null;
  var KLJUC = "potjera_zvuk";
  var ukljucen = true;
  try { ukljucen = localStorage.getItem(KLJUC) !== "0"; } catch (e) {}

  function audio() {
    var AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return null;
    try {
      if (!ctx) { ctx = new AC(); izlaz = ctx.createGain(); izlaz.gain.value = 0.5; izlaz.connect(ctx.destination); }
      if (ctx.state === "suspended") ctx.resume();
    } catch (e) { return null; }
    return ctx;
  }
  // preglednik pušta zvuk tek nakon prvog dodira / tipke
  ["pointerdown", "keydown", "touchstart"].forEach(function (t) { document.addEventListener(t, audio, true); });

  // ton: [frekvencija, početak (s), trajanje (s), oblik, glasnoća, završna frekvencija]
  var ZVUKOVI = {
    ulaz:    [[520, 0, .08, "triangle", .5], [780, .08, .12, "triangle", .5]],
    start:   [[262, 0, .18, "sawtooth", .25], [330, .12, .18, "sawtooth", .25], [392, .24, .18, "sawtooth", .25], [523, .36, .5, "sawtooth", .3]],
    pitanje: [[660, 0, .07, "sine", .35], [990, .06, .1, "sine", .3]],
    odabir:  [[180, 0, .09, "square", .3], [360, .05, .1, "square", .2]],
    tocno:   [[660, 0, .12, "triangle", .6], [880, .1, .12, "triangle", .6], [1320, .2, .3, "triangle", .5]],
    netocno: [[220, 0, .16, "sawtooth", .35], [147, .15, .36, "sawtooth", .35]],
    tik:     [[1400, 0, .045, "square", .18]],
    korak:   [[440, 0, .16, "triangle", .5, 880]],
    lovac:   [[120, 0, .28, "sine", 1, 45], [70, 0, .35, "square", .3, 40]],
    ponuda:  [[392, 0, .14, "triangle", .4], [523, .12, .14, "triangle", .4], [784, .24, .36, "triangle", .45]],
    alarm:   [[880, 0, .12, "square", .2], [660, .14, .12, "square", .2], [880, .28, .12, "square", .2], [660, .42, .12, "square", .2]],
    uhvacen: [[392, 0, .22, "sawtooth", .35], [311, .2, .22, "sawtooth", .35], [233, .4, .22, "sawtooth", .35], [110, .6, .8, "sawtooth", .45, 55]],
    prosao:  [[523, 0, .13, "triangle", .55], [659, .12, .13, "triangle", .55], [784, .24, .13, "triangle", .55], [1047, .36, .55, "triangle", .6]],
    pobjeda: [[523, 0, .14, "sawtooth", .25], [523, .16, .14, "sawtooth", .25], [523, .32, .14, "sawtooth", .25], [698, .48, .4, "sawtooth", .3],
              [659, .9, .16, "sawtooth", .25], [784, 1.08, .8, "sawtooth", .35], [1047, 1.08, .8, "triangle", .35]]
  };

  function zvuk(ime, odgoda) {
    var c = ukljucen && audio();
    if (!c || !ZVUKOVI[ime]) return;
    var t0 = c.currentTime + (odgoda || 0);
    ZVUKOVI[ime].forEach(function (n) {
      try {
        var o = c.createOscillator(), g = c.createGain(), t = t0 + n[1];
        o.type = n[3]; o.frequency.setValueAtTime(n[0], t);
        if (n[5]) o.frequency.exponentialRampToValueAtTime(n[5], t + n[2]);
        g.gain.setValueAtTime(0.0001, t);
        g.gain.exponentialRampToValueAtTime(n[4], t + 0.012);
        g.gain.exponentialRampToValueAtTime(0.0001, t + n[2]);
        o.connect(g); g.connect(izlaz); o.start(t); o.stop(t + n[2] + 0.02);
      } catch (e) {}
    });
  }

  // ---------------- animacije ----------------
  var stil = document.createElement("style");
  stil.textContent =
    ".fx-sloj{position:fixed;left:0;top:0;width:100%;height:100%;pointer-events:none;z-index:50}" +
    ".fx-bljesak{animation:fxBljesak .7s ease-out forwards}" +
    "@keyframes fxBljesak{from{opacity:.55}to{opacity:0}}" +
    ".fx-tresi{animation:fxTresi .5s ease-out}" +
    "@keyframes fxTresi{15%{transform:translate(-10px,3px)}30%{transform:translate(9px,-3px)}45%{transform:translate(-7px,2px)}60%{transform:translate(5px,-1px)}80%{transform:translate(-2px,0)}}" +
    ".fx-najava{position:fixed;left:0;right:0;top:0;padding:1.6vh 8px;text-align:center;font-weight:900;font-style:italic;letter-spacing:.16em;font-size:clamp(18px,4vh,44px);color:#fff;background:linear-gradient(90deg,transparent,#1f6bff 25%,#0b3bb0 75%,transparent);pointer-events:none;z-index:51;animation:fxNajava 1.6s ease forwards}" +
    "@keyframes fxNajava{0%{opacity:0;transform:translateX(-100%)}20%,75%{opacity:1;transform:none}100%{opacity:0;transform:translateX(100%)}}" +
    ".fx-gumb{position:fixed;right:8px;bottom:8px;z-index:52;width:40px;height:40px;border-radius:50%;border:1px solid #6f8fe0;background:#0a1746cc;color:#fff;font-size:18px;cursor:pointer;padding:0}" +
    "@media (prefers-reduced-motion:reduce){.fx-tresi,.fx-bljesak{animation:none;opacity:0}.fx-najava{animation-name:fxBlijedi}@keyframes fxBlijedi{0%,100%{opacity:0}20%,75%{opacity:1}}}";
  document.head.appendChild(stil);

  function privremeno(el, ms) { document.body.appendChild(el); setTimeout(function () { el.remove(); }, ms); }
  function bljesak(boja) {
    var d = document.createElement("div");
    d.className = "fx-sloj fx-bljesak";
    d.style.background = "radial-gradient(circle,transparent 30%," + boja + ")";
    privremeno(d, 750);
  }
  function tresi() {
    var el = document.querySelector("main") || document.body;
    el.classList.remove("fx-tresi"); void el.offsetWidth; el.classList.add("fx-tresi");
    setTimeout(function () { el.classList.remove("fx-tresi"); }, 550);
  }
  function najava(tekst) {
    var stara = document.querySelector(".fx-najava"); if (stara) stara.remove();
    var d = document.createElement("div"); d.className = "fx-najava"; d.textContent = tekst;
    privremeno(d, 1650);
  }
  function konfeti() {
    if (window.matchMedia && matchMedia("(prefers-reduced-motion:reduce)").matches) return;
    var cv = document.createElement("canvas"); cv.className = "fx-sloj";
    cv.width = innerWidth; cv.height = innerHeight;
    var g = cv.getContext("2d"), boje = ["#ffc83d", "#1f6bff", "#e3212f", "#14a85c", "#fff"], c = [];
    for (var i = 0; i < 160; i++) c.push({ x: Math.random() * cv.width, y: -Math.random() * cv.height * .8, vx: Math.random() * 2 - 1,
      vy: 2 + Math.random() * 4, r: Math.random() * 6.3, s: 5 + Math.random() * 7, b: boje[i % boje.length] });
    privremeno(cv, 3600);
    var t0 = performance.now();
    (function korak(t) {
      g.clearRect(0, 0, cv.width, cv.height);
      c.forEach(function (p) {
        p.x += p.vx; p.y += p.vy; p.r += .12;
        g.save(); g.translate(p.x, p.y); g.rotate(p.r); g.fillStyle = p.b; g.fillRect(-p.s / 2, -p.s / 4, p.s, p.s / 2); g.restore();
      });
      if (t - t0 < 3500 && cv.isConnected) requestAnimationFrame(korak);
    })(t0);
  }

  function gumbZvuka() {
    var b = document.createElement("button");
    b.type = "button"; b.className = "fx-gumb"; b.setAttribute("aria-label", "Zvuk");
    var osvjezi = function () { b.textContent = ukljucen ? "🔊" : "🔇"; };
    b.onclick = function () {
      ukljucen = !ukljucen;
      try { localStorage.setItem(KLJUC, ukljucen ? "1" : "0"); } catch (e) {}
      osvjezi(); zvuk("ulaz");
    };
    osvjezi(); document.body.appendChild(b);
  }
  if (document.body) gumbZvuka(); else document.addEventListener("DOMContentLoaded", gumbZvuka);

  window.Efekti = { zvuk: zvuk, bljesak: bljesak, tresi: tresi, najava: najava, konfeti: konfeti };
})();
