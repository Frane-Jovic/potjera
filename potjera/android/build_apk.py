# -*- coding: utf-8 -*-
"""Gradi standalone Potjera.apk (cijeli poslužitelj igre + WebView su unutar APK-a).

Pokretanje:  python potjera/android/build_apk.py
Alatni lanac (JDK 17 + Android SDK build-tools 34 + android.jar) očekuje se u
C:\\Users\\frane\\.lmstudio\\scratchpads\\pg\\potjera_build ili u mapi iz env varijable POTJERA_TOOLCHAIN.
"""
import os, shutil, subprocess, sys, zipfile

AND = os.path.dirname(os.path.abspath(__file__))
POTJERA = os.path.dirname(AND)
WS = os.path.dirname(POTJERA)
TC = os.environ.get("POTJERA_TOOLCHAIN", r"C:\Users\frane\.lmstudio\scratchpads\pg\potjera_build")
SDK = os.path.join(TC, "sdk")
BT = os.path.join(SDK, "build-tools", "34.0.0")
JAR = os.path.join(SDK, "platforms", "android-34", "android.jar")
JDK = os.path.join(TC, "jdk", "jdk-17.0.21.1+2", "bin")
KS = os.path.join(TC, "potjera.keystore")
WORK = os.environ.get("POTJERA_WORK", os.path.join(os.path.dirname(TC), "potjera_apk_build"))
OUT_APK = os.path.join(POTJERA, "Potjera.apk")

env = dict(os.environ, JAVA_HOME=os.path.dirname(JDK))

def run(args, timeout=300, quiet=False):
    if not quiet:
        print(">>", " ".join(args)[:160], flush=True)
    r = subprocess.run(args, capture_output=True, text=True, env=env, timeout=timeout,
                       encoding="utf-8", errors="replace")
    if r.stdout.strip() and not quiet:
        print(r.stdout.strip()[-900:], flush=True)
    if r.stderr.strip() and not quiet:
        print("STDERR:", r.stderr.strip()[-900:], flush=True)
    if r.returncode != 0:
        print(r.stdout[-2000:]); print(r.stderr[-2000:])
        raise SystemExit("FAIL: " + " ".join(args)[:140])
    return r

# 0) očisti radni direktorij
if os.path.isdir(WORK):
    shutil.rmtree(WORK)
os.makedirs(WORK)

# 1) assets = static/* + kviz_podaci.json (ravna imena datoteka)
assets = os.path.join(WORK, "assets")
os.makedirs(assets)
static_dir = os.path.join(POTJERA, "static")
for f in sorted(os.listdir(static_dir)):
    p = os.path.join(static_dir, f)
    if os.path.isfile(p):
        shutil.copyfile(p, os.path.join(assets, f))
shutil.copyfile(os.path.join(POTJERA, "kviz_podaci.json"), os.path.join(assets, "kviz_podaci.json"))
print("assets:", ", ".join(sorted(os.listdir(assets))), flush=True)

# 2) aapt2 compile + link
reszip = os.path.join(WORK, "res.zip")
base_apk = os.path.join(WORK, "base.apk")
gen = os.path.join(WORK, "gen")
run([os.path.join(BT, "aapt2.exe"), "compile", "--dir", os.path.join(AND, "res"), "-o", reszip])
run([os.path.join(BT, "aapt2.exe"), "link", "-o", base_apk,
     "--manifest", os.path.join(AND, "AndroidManifest.xml"), "-I", JAR, "-R", reszip,
     "-A", assets, "--java", gen, "--min-sdk-version", "21", "--target-sdk-version", "34",
     "--auto-add-overlay"])
print("aapt2 OK", flush=True)

# 3) javac
obj = os.path.join(WORK, "obj")
os.makedirs(obj)
srcdir = os.path.join(AND, "src", "hr", "potjera")
solodir = os.path.join(srcdir, "solo")
jf = [os.path.join(srcdir, n) for n in ("Json.java", "PotjeraIgra.java", "PotjeraServer.java", "MainActivity.java", "MenuActivity.java", "JoinActivity.java", "IgracActivity.java")]
jf += [os.path.join(solodir, n) for n in ("Pitanja.java", "SoloIgra.java", "SoloActivity.java")]
rjava = None
for root, _, files in os.walk(gen):
    for f in files:
        if f == "R.java":
            rjava = os.path.join(root, f)
if rjava is None:
    raise SystemExit("R.java nije generiran")
jf.append(rjava)
run([os.path.join(JDK, "javac.exe"), "-encoding", "UTF-8", "-source", "8", "-target", "8",
     "-bootclasspath", JAR, "-classpath", JAR, "-d", obj] + jf)
print("javac OK", flush=True)

# 4) d8 -> classes.dex
dexdir = os.path.join(WORK, "dex")
os.makedirs(dexdir)
classes = []
for root, _, files in os.walk(obj):
    for f in files:
        if f.endswith(".class"):
            classes.append(os.path.join(root, f))
run(["cmd", "/c", os.path.join(BT, "d8.bat"), "--release", "--lib", JAR, "--min-api", "21",
     "--output", dexdir] + classes)
print("d8 OK", flush=True)

# 5) ubaci classes.dex u APK
work_apk = os.path.join(WORK, "work.apk")
shutil.copyfile(base_apk, work_apk)
with zipfile.ZipFile(work_apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(os.path.join(dexdir, "classes.dex"), "classes.dex")

# 6) zipalign
aligned = os.path.join(WORK, "aligned.apk")
run([os.path.join(BT, "zipalign.exe"), "-f", "4", work_apk, aligned])
print("zipalign OK", flush=True)

# 7) potpis
for f in (OUT_APK, OUT_APK + ".idsig"):
    if os.path.exists(f):
        os.remove(f)
run(["cmd", "/c", os.path.join(BT, "apksigner.bat"), "sign", "--ks", KS,
     "--ks-pass", "pass:android", "--key-pass", "pass:android", "--v4-signing-enabled", "false",
     "--out", OUT_APK, aligned])
run(["cmd", "/c", os.path.join(BT, "apksigner.bat"), "verify", OUT_APK])
badging = run([os.path.join(BT, "aapt2.exe"), "dump", "badging", OUT_APK], quiet=True).stdout
for ln in badging.splitlines():
    if ln.startswith(("package:", "application-label", "launchable-activity", "leanback-launchable-activity",
                      "sdkVersion", "targetSdkVersion")):
        print("  ", ln, flush=True)
with zipfile.ZipFile(OUT_APK) as z:
    imena = z.namelist()
    for potrebno in ("classes.dex", "assets/kviz_podaci.json", "assets/tv.html", "assets/igrac.html", "assets/efekti.js",
                     "assets/index.html", "assets/sw.js", "assets/manifest.webmanifest",
                     "assets/icon-192.png", "assets/icon-512.png", "AndroidManifest.xml"):
        assert potrebno in imena, "NEDOSTAJE u APK: " + potrebno
    dex = z.read("classes.dex")
    for oznaka in (b"Lhr/potjera/MenuActivity;", b"Lhr/potjera/MainActivity;", b"Lhr/potjera/PotjeraIgra;",
                   b"Lhr/potjera/PotjeraServer;", b"Lhr/potjera/solo/SoloActivity;", b"Lhr/potjera/solo/SoloIgra;",
                   b"Lhr/potjera/solo/Pitanja;", b"TextToSpeech"):
        assert oznaka in dex, "NEDOSTAJE u dexu: " + str(oznaka)
print("APK GOTOV:", OUT_APK, os.path.getsize(OUT_APK), "bajtova", flush=True)
