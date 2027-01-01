import socket, struct, sys, time
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
s.bind(("", 53317))
for ip in {"0.0.0.0", *socket.gethostbyname_ex(socket.gethostname())[2]}:
    try: s.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, socket.inet_aton("224.0.0.167") + socket.inet_aton(ip))
    except OSError as e: print("join", ip, e)
s.settimeout(1); end = time.time() + int(sys.argv[1]); n = 0
while time.time() < end:
    try: d, a = s.recvfrom(4096); n += 1; print("multicast od", a, d[:160])
    except TimeoutError: pass
print("odebrane ogloszenia:", n)
