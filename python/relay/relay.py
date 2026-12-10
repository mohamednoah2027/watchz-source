#!/usr/bin/env python3
"""watchz relay: one sender per room pushes the screen stream, up to 7 viewers pull it.
Packets are the same as the local app: [type 1B][pts 8B][len 4B][payload]. The relay never looks into payloads
(they can be encrypted end to end); it only needs the 13 byte header.
Hello lines (first line on every connection, max 1 KB):
  sender : WZRELAY SEND <room> <secret> <viewertoken>
  sender : WZRELAY VTUN <room> <secret> <id>        (opened on request, carries one voice listener)
  viewer : WZSCR1 <room>~<viewertoken>               (screen, same hello as the local app)
  viewer : WOTCHZ-VOICE <room>~<viewertoken>         (voice, same hello as the local app)
"""
import asyncio, hmac, os, re, socket, struct, sys, time

PORT = int(os.environ.get("WZ_PORT", "8443"))
MAX_VIEWERS = int(os.environ.get("WZ_MAX_VIEWERS", "7"))
MAX_ROOMS = int(os.environ.get("WZ_MAX_ROOMS", "5"))
MAX_CONN = int(os.environ.get("WZ_MAX_CONN", "200"))
SOFT_BUF = int(os.environ.get("WZ_SOFT_BUF", str(256 * 1024)))   # about 0.5 s of video at 4 Mbit/s
HARD_BUF = SOFT_BUF * 8                                          # a viewer this far behind is cut loose
HELLO_TIMEOUT = 8
ROOM_GRACE = 600
KEY_GAP = 0.3
T_PING, T_CONFIG, T_KEY, T_DELTA, T_AUDIO, T_STATUS = 0, 1, 2, 3, 4, 6
ID_RE = re.compile(r"^[A-Za-z0-9]{8,40}$")
TOK_RE = re.compile(r"^[A-Za-z0-9_.\-]{4,64}$")

rooms = {}
conns = 0
bad = {}   # ip -> [count, until]


def log(*a):
    print(time.strftime("%H:%M:%S"), *a, flush=True)


def ws_frame(data, op=2):
    n = len(data)
    if n < 126:
        h = bytes([0x80 | op, n])
    elif n < 65536:
        h = bytes([0x80 | op, 126]) + struct.pack(">H", n)
    else:
        h = bytes([0x80 | op, 127]) + struct.pack(">Q", n)
    return h + data


def pkt(t, payload=b"", pts=0):
    return struct.pack(">BqI", t, pts, len(payload)) + payload


class Viewer:
    def __init__(self, w, addr, ws=False):
        self.w, self.addr, self.wait_key, self.dropped, self.ws = w, addr, True, 0, ws

    def buf(self):
        try:
            return self.w.transport.get_write_buffer_size()
        except Exception:
            return 0

    def send(self, data):
        try:
            if self.ws:
                data = ws_frame(data)
            self.w.write(data)
        except Exception:
            pass


class Room:
    def __init__(self, rid, secret, vtoken):
        self.id, self.secret, self.vtoken = rid, secret, vtoken
        self.sender = None            # StreamWriter of the sender
        self.viewers = []
        self.voice = 0
        self.config = None
        self.status = pkt(T_STATUS, b"idle")
        self.last_k = 0.0
        self.pending = {}             # voice tunnel id -> (future)
        self.next_id = 1
        self.gone_at = None
        self.frames = 0

    def ask_key(self, force=False):
        now = time.monotonic()
        if self.sender is not None and (force or now - self.last_k > KEY_GAP):
            self.last_k = now
            try:
                self.sender.write(b"K")
            except Exception:
                pass

    def broadcast(self, data):
        for v in self.viewers:
            v.send(data)


async def read_line(r):
    line = await asyncio.wait_for(r.readuntil(b"\n"), HELLO_TIMEOUT)
    return line.decode("ascii", "replace").strip()


def tune(w):
    s = w.get_extra_info("socket")
    if s is not None:
        try:
            s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            s.setsockopt(socket.SOL_SOCKET, socket.SO_KEEPALIVE, 1)
            if hasattr(socket, "TCP_KEEPIDLE"):
                s.setsockopt(socket.IPPROTO_TCP, socket.TCP_KEEPIDLE, 30)
                s.setsockopt(socket.IPPROTO_TCP, socket.TCP_KEEPINTVL, 10)
                s.setsockopt(socket.IPPROTO_TCP, socket.TCP_KEEPCNT, 4)
        except Exception:
            pass


async def close(w):
    try:
        w.close()
    except Exception:
        pass


async def handle(r, w):
    global conns
    ip = (w.get_extra_info("peername") or ("?",))[0]
    b = bad.get(ip)
    if conns >= MAX_CONN or (b and b[1] > time.time()):
        await close(w)
        return
    conns += 1
    tune(w)
    try:
        try:
            hello = await read_line(r)
        except Exception:
            await fail(ip, w)
            return
        p = hello.split()
        if len(p) == 5 and p[0] == "WZRELAY" and p[1] == "SEND":
            await do_send(r, w, ip, p[2], p[3], p[4])
        elif len(p) == 5 and p[0] == "WZRELAY" and p[1] == "VTUN":
            await do_vtun(r, w, ip, p[2], p[3], p[4])
        elif len(p) == 2 and p[0] in ("WZSCR1", "WOTCHZ-VOICE") and "~" in p[1]:
            room, vt = p[1].split("~", 1)
            if p[0] == "WZSCR1":
                await do_view(r, w, ip, room, vt)
            else:
                await do_voice(r, w, ip, room, vt, hello)
        else:
            await fail(ip, w)
    except (asyncio.IncompleteReadError, ConnectionError, asyncio.TimeoutError):
        pass
    except Exception as e:
        log("error", ip, repr(e))
    finally:
        conns -= 1
        await close(w)


async def fail(ip, w):
    b = bad.setdefault(ip, [0, 0])
    b[0] += 1
    if b[0] >= 10:
        b[1] = time.time() + 60
        b[0] = 0
    await close(w)


def get_room(room, vt):
    rm = rooms.get(room)
    if rm is None or not hmac.compare_digest(rm.vtoken, vt):
        return None
    return rm


# ---------------------------------------------------------------- sender
async def do_send(r, w, ip, room, secret, vtoken):
    if not (ID_RE.match(room) and TOK_RE.match(secret) and TOK_RE.match(vtoken)):
        await fail(ip, w)
        return
    rm = rooms.get(room)
    if rm is None:
        if len(rooms) >= MAX_ROOMS:
            w.write(b"FULL\n")
            await close(w)
            return
        rm = rooms[room] = Room(room, secret, vtoken)
    elif not hmac.compare_digest(rm.secret, secret):
        await fail(ip, w)
        return
    else:
        rm.vtoken = vtoken
    old = rm.sender
    if old is not None:
        await close(old)
    rm.sender = w
    rm.gone_at = None
    w.write(b"OK\n")
    log("sender up", room, ip)
    rm.status = pkt(T_STATUS, b"idle")
    rm.broadcast(rm.status)
    for v in rm.viewers:
        v.wait_key = True
    rm.ask_key(True)
    try:
        while True:
            h = await r.readexactly(13)
            t, pts, ln = struct.unpack(">BqI", h)
            if ln > 8 * 1024 * 1024:
                break
            body = await r.readexactly(ln) if ln else b""
            if rm.sender is not w:
                break
            forward(rm, t, h + body)
    except (asyncio.IncompleteReadError, ConnectionError):
        pass
    finally:
        if rm.sender is w:
            rm.sender = None
            rm.status = pkt(T_STATUS, b"idle")
            rm.broadcast(rm.status)
            rm.gone_at = time.time()
            log("sender down", room)
            asyncio.get_event_loop().call_later(ROOM_GRACE + 1, reap, rm)


def reap(rm):
    if rm.sender is None and rm.gone_at and time.time() - rm.gone_at >= ROOM_GRACE and rooms.get(rm.id) is rm:
        for v in list(rm.viewers):
            try:
                v.w.close()
            except Exception:
                pass
        del rooms[rm.id]
        log("room removed", rm.id)


def forward(rm, t, data):
    if t == T_CONFIG:
        rm.config = data
        for v in rm.viewers:
            v.wait_key = True
            v.send(data)
    elif t == T_STATUS:
        rm.status = data
        rm.broadcast(data)
    elif t in (T_KEY, T_DELTA):
        rm.frames += 1
        need_key = False
        for v in list(rm.viewers):
            if t == T_KEY:
                v.wait_key = False
            elif v.wait_key:
                continue
            bsz = v.buf()
            if bsz > HARD_BUF:
                v.dropped += 1
                try:
                    v.w.transport.abort()
                except Exception:
                    pass
                continue
            if bsz > SOFT_BUF and t == T_DELTA:
                v.wait_key = True      # this viewer is behind: skip to the next key frame
                v.dropped += 1
                need_key = True
                continue
            v.send(data)
        if need_key:
            rm.ask_key()
    elif t == T_AUDIO:
        for v in rm.viewers:
            if v.buf() < SOFT_BUF // 2:
                v.send(data)


# ---------------------------------------------------------------- viewer (screen)
async def do_view(r, w, ip, room, vt):
    rm = get_room(room, vt) if ID_RE.match(room) and TOK_RE.match(vt) else None
    if rm is None:
        await fail(ip, w)
        return
    if len(rm.viewers) >= MAX_VIEWERS:
        w.write(b"FULL\n")
        await close(w)
        return
    w.write(b"OK\n")
    v = Viewer(w, ip)
    v.send(rm.status)
    if rm.config:
        v.send(rm.config)
    rm.viewers.append(v)
    log("viewer joined", room, ip, len(rm.viewers))
    rm.ask_key(True)
    try:
        while True:
            c = await r.readexactly(1)
            if c == b"K":
                v.wait_key = True
                rm.ask_key()
    except (asyncio.IncompleteReadError, ConnectionError):
        pass
    finally:
        if v in rm.viewers:
            rm.viewers.remove(v)
        log("viewer left", room, ip, len(rm.viewers))


# ---------------------------------------------------------------- voice (pipe viewer <-> sender through a tunnel)
async def do_voice(r, w, ip, room, vt, hello):
    rm = get_room(room, vt) if ID_RE.match(room) and TOK_RE.match(vt) else None
    if rm is None or rm.sender is None or rm.voice >= MAX_VIEWERS:
        await fail(ip, w) if rm is None else await close(w)
        return
    tid = rm.next_id
    rm.next_id += 1
    fut = asyncio.get_event_loop().create_future()
    rm.pending[tid] = fut
    rm.voice += 1
    try:
        rm.sender.write(b"V" + struct.pack(">I", tid))
        try:
            tr, tw = await asyncio.wait_for(fut, 6)
        except asyncio.TimeoutError:
            return
        tw.write((hello + "\n").encode())
        await pipe(r, w, tr, tw)
    finally:
        rm.pending.pop(tid, None)
        rm.voice -= 1


async def do_vtun(r, w, ip, room, secret, tid):
    rm = rooms.get(room)
    if rm is None or not hmac.compare_digest(rm.secret, secret) or not tid.isdigit():
        await fail(ip, w)
        return
    fut = rm.pending.get(int(tid))
    if fut is None or fut.done():
        await close(w)
        return
    done = asyncio.get_event_loop().create_future()
    fut.set_result((r, w))
    # the viewer side task owns the pipe and closes both sockets; wait here until the tunnel socket is closed
    try:
        while not w.is_closing():
            await asyncio.sleep(0.5)
    finally:
        pass


async def pipe(r1, w1, r2, w2):
    async def cp(src, dst):
        try:
            while True:
                d = await src.read(4096)
                if not d:
                    break
                dst.write(d)
                if dst.transport.get_write_buffer_size() > 64 * 1024:
                    await dst.drain()
        except Exception:
            pass
        finally:
            await close(dst)
            await close(src)
    await asyncio.gather(cp(r1, w2), cp(r2, w1))


# ---------------------------------------------------------------- web viewer (HTTP page + WebSocket), same rooms
import base64, hashlib, urllib.parse
WEB_PORT = int(os.environ.get("WZ_WEB_PORT", "8080"))
WEB_DEBUG = os.environ.get("WZ_DEBUG") == "1"
HERE = os.path.dirname(os.path.abspath(__file__))
WS_GUID = b"258EAFA5-E914-47DA-95CA-C5AB0DC85B11"


def http_reply(w, code, ctype, body, extra=""):
    if isinstance(body, str):
        body = body.encode()
    w.write(("HTTP/1.1 %s\r\nContent-Type: %s\r\nContent-Length: %d\r\nCache-Control: no-store\r\n"
             "X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n%s\r\n"
             % (code, ctype, len(body), extra)).encode() + body)


async def web_handle(r, w):
    global conns
    ip = (w.get_extra_info("peername") or ("?",))[0]
    b = bad.get(ip)
    if conns >= MAX_CONN or (b and b[1] > time.time()):
        await close(w)
        return
    conns += 1
    tune(w)
    try:
        try:
            head = await asyncio.wait_for(r.readuntil(b"\r\n\r\n"), HELLO_TIMEOUT)
        except Exception:
            await close(w)
            return
        lines = head.decode("latin-1").split("\r\n")
        parts = lines[0].split(" ")
        if len(parts) < 2 or parts[0] != "GET":
            await fail(ip, w)
            return
        hd = {}
        for ln in lines[1:]:
            if ":" in ln:
                k, v = ln.split(":", 1)
                hd[k.strip().lower()] = v.strip()
        u = urllib.parse.urlparse(parts[1])
        if u.path == "/ws" and hd.get("upgrade", "").lower() == "websocket" and "sec-websocket-key" in hd:
            q = urllib.parse.parse_qs(u.query)
            room, vt = (q.get("room") or [""])[0], (q.get("token") or [""])[0]
            rm = get_room(room, vt) if ID_RE.match(room) and TOK_RE.match(vt) else None
            if rm is None:
                http_reply(w, "403 Forbidden", "text/plain", "no")
                await fail(ip, w)
                return
            if len(rm.viewers) >= MAX_VIEWERS:
                http_reply(w, "503 Service Unavailable", "text/plain", "FULL")
                return
            acc = base64.b64encode(hashlib.sha1(hd["sec-websocket-key"].encode() + WS_GUID).digest()).decode()
            w.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                     "Sec-WebSocket-Accept: %s\r\n\r\n" % acc).encode())
            await do_ws(r, w, ip, rm)
        elif u.path in ("/", "/index.html"):
            try:
                body = open(os.path.join(HERE, "index.html"), "rb").read()
            except OSError:
                http_reply(w, "404 Not Found", "text/plain", "missing page")
                return
            http_reply(w, "200 OK", "text/html; charset=utf-8", body)
        elif u.path == "/report" and WEB_DEBUG:
            log("REPORT", urllib.parse.unquote(u.query)[:500])
            http_reply(w, "200 OK", "text/plain", "ok")
        else:
            http_reply(w, "404 Not Found", "text/plain", "not found")
        await w.drain()
    except (asyncio.IncompleteReadError, ConnectionError, asyncio.TimeoutError):
        pass
    except Exception as e:
        log("web error", ip, repr(e))
    finally:
        conns -= 1
        await close(w)


async def do_ws(r, w, ip, rm):
    v = Viewer(w, ip, ws=True)
    v.send(rm.status)
    if rm.config:
        v.send(rm.config)
    rm.viewers.append(v)
    log("web viewer joined", rm.id, ip, len(rm.viewers))
    rm.ask_key(True)
    try:
        while True:
            b0, b1 = await r.readexactly(2)
            op, ln = b0 & 0x0F, b1 & 0x7F
            if ln == 126:
                ln = struct.unpack(">H", await r.readexactly(2))[0]
            elif ln == 127:
                ln = struct.unpack(">Q", await r.readexactly(8))[0]
            if ln > 4096:
                break
            mask = await r.readexactly(4) if b1 & 0x80 else b"\0\0\0\0"
            data = bytes(c ^ mask[i % 4] for i, c in enumerate(await r.readexactly(ln))) if ln else b""
            if op == 8:
                break
            if op == 9:
                w.write(ws_frame(data, 10))
            elif op in (1, 2) and data == b"K":
                v.wait_key = True
                rm.ask_key()
    except (asyncio.IncompleteReadError, ConnectionError):
        pass
    finally:
        if v in rm.viewers:
            rm.viewers.remove(v)
        log("web viewer left", rm.id, ip, len(rm.viewers))


async def main():
    srv = await asyncio.start_server(handle, "0.0.0.0", PORT, limit=65536, backlog=128)
    log("watchz relay listening on", PORT, "max viewers", MAX_VIEWERS)
    ctx = None
    cert, key = os.environ.get("WZ_CERT"), os.environ.get("WZ_KEY")
    if cert and key:
        import ssl
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ctx.load_cert_chain(cert, key)
    web = await asyncio.start_server(web_handle, "0.0.0.0", WEB_PORT, limit=65536, backlog=128, ssl=ctx)
    log("web viewer on", WEB_PORT, "tls" if ctx else "plain")
    async with srv, web:
        await asyncio.gather(srv.serve_forever(), web.serve_forever())


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
