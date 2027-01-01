# Mini serwer DNS jak Tarcza: przekazuje dalej, opcjonalnie NXDOMAIN dla AAAA dns.msftncsi.com (jak ochrona przed rebindingiem).
import socket, sys, threading
up = sys.argv[1]
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.bind(("127.0.0.1", 53))
def name(q):
    i, o = 12, []
    while q[i]: o.append(q[i+1:i+1+q[i]].decode("latin1")); i += q[i] + 1
    return ".".join(o).lower(), int.from_bytes(q[i+1:i+3], "big")
def serve(q, a):
    n, t = name(q)
    if (n == "dns.msftncsi.com" and t == 28) or n.endswith("doubleclick.net"):
        r = q[:2] + b"\x81\x83" + q[4:6] + b"\0\0\0\0\0\0" + q[12:12+len(q[12:].split(b"\0",1)[0])+5]
        s.sendto(r, a); return
    u = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); u.settimeout(4)
    try: u.sendto(q, (up, 53)); s.sendto(u.recv(4096), a)
    except OSError: pass
while True:
    try: q, a = s.recvfrom(4096)
    except OSError: continue
    threading.Thread(target=serve, args=(q, a), daemon=True).start()
