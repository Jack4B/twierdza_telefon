# Udaje telefon z LocalSend: ogłasza się w sieci i sprawdza, czy LocalSend na tym komputerze odpowie (POST /register).
import json, socket, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, HTTPServer
ip = sys.argv[1]; got = []
me = dict(alias="Telefon", version="2.1", deviceModel="Probe", deviceType="mobile", fingerprint="probe123", port=53999, protocol="http", download=False)
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_POST(self):
        b = self.rfile.read(int(self.headers.get("content-length") or 0)); got.append((self.path, self.client_address[0], b[:120]))
        r = json.dumps(me).encode(); self.send_response(200); self.send_header("content-type", "application/json"); self.send_header("content-length", str(len(r))); self.end_headers(); self.wfile.write(r)
threading.Thread(target=HTTPServer(("0.0.0.0", 53999), H).serve_forever, daemon=True).start()
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("", 53317))
s.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, socket.inet_aton("224.0.0.167") + socket.inet_aton(ip))
s.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(ip)); s.settimeout(0.5)
seen = 0; end = time.time() + 9; nxt = 0
while time.time() < end and not got:
    if time.time() > nxt: s.sendto(json.dumps({**me, "announce": True, "announcement": True}).encode(), ("224.0.0.167", 53317)); nxt = time.time() + 2
    try:
        d, a = s.recvfrom(4096)
        if b"probe123" not in d: seen += 1; print("  LocalSend oglasza sie z", a, d[:140])
    except (TimeoutError, OSError): pass
print("  WYNIK: LocalSend odpowiedzial telefonowi:", "TAK" if got else "NIE", got[:1], "| ogloszen:", seen)
