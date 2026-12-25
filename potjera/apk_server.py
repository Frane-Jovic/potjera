# -*- coding: utf-8 -*-
"""Mali HTTP server koji posluzuje Potjera.apk mobitelu preko Wi-Fi (LAN).
Pokreni: python apk_server.py   (ili pokreni_apk_server.bat)
Mobitel (ista Wi-Fi): otvori adresu koju ispise skripta."""
import http.server
import os
import socket

HERE = os.path.dirname(os.path.abspath(__file__))
APK_PATH = os.path.join(HERE, "Potjera.apk")
PORT = 8090


def lan_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def _send_apk(self):
        if not os.path.isfile(APK_PATH):
            self.send_error(404, "Potjera.apk ne postoji")
            return
        size = os.path.getsize(APK_PATH)
        self.send_response(200)
        self.send_header("Content-Type", "application/vnd.android.package-archive")
        self.send_header("Content-Disposition", 'attachment; filename="Potjera.apk"')
        self.send_header("Content-Length", str(size))
        self.end_headers()
        with open(APK_PATH, "rb") as f:
            while True:
                chunk = f.read(65536)
                if not chunk:
                    break
                try:
                    self.wfile.write(chunk)
                except (BrokenPipeError, ConnectionResetError):
                    break

    def do_GET(self):
        path = self.path.split("?")[0]
        if path in ("/", "/index.html"):
            ip = lan_ip()
            html = (
                "<!doctype html><html lang='hr'><meta charset='utf-8'>"
                "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                "<title>Potjera APK</title>"
                "<body style='font-family:system-ui;background:#101522;color:#fff;text-align:center;padding:40px'>"
                "<h1>📲 Potjera — preuzimanje</h1>"
                "<p>Klikni da skineš aplikaciju na mobitel:</p>"
                "<p><a href='/Potjera.apk' style='display:inline-block;padding:18px 34px;background:#e3b341;color:#101522;"
                "font-weight:800;font-size:20px;border-radius:14px;text-decoration:none'>⬇ SKINI Potjera.apk</a></p>"
                "<p style='opacity:.7'>Zatim otvori preuzeti fajl → \"Instaliraj\"<br>"
                "(ako pita, dopusti „Instalacija nepoznatih aplikacija\")</p>"
                "<p style='opacity:.5;font-size:13px'>Adresa: http://%s:%d/Potjera.apk</p>"
                "</body></html>" % (ip, PORT)
            ).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(html)))
            self.end_headers()
            self.wfile.write(html)
        elif path == "/Potjera.apk":
            self._send_apk()
        else:
            self.send_error(404)

    def do_HEAD(self):
        if self.path.split("?")[0] == "/Potjera.apk":
            size = os.path.getsize(APK_PATH) if os.path.isfile(APK_PATH) else 0
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Length", str(size))
            self.end_headers()
        else:
            self.send_response(200)
            self.end_headers()


if __name__ == "__main__":
    if not os.path.isfile(APK_PATH):
        print("GRESKA: ne nalazim", APK_PATH)
        raise SystemExit(1)
    srv = http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    print("Potjera APK server radi.")
    print("Na mobitelu (ista Wi-Fi) otvori:  http://%s:%d/" % (lan_ip(), PORT))
    print("Direktan link:                    http://%s:%d/Potjera.apk" % (lan_ip(), PORT))
    print("(PC mora ostati ukljucen dok mobitel skida. Za prekid: Ctrl+C)")
    srv.serve_forever()
