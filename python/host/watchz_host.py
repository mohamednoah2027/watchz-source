#!/usr/bin/env python3
"""
watchz host for the computer (Python).

What this file does, in order:
  1. runs ffmpeg to capture the screen (or a test pattern) and encode it to H.264
  2. cuts the H.264 stream into frames and wraps each one in the watchz packet:
         [type 1 byte][pts 8 bytes][length 4 bytes][payload]
  3. encrypts the payload with AES-GCM, so the relay server can never see the screen
  4. sends the packets to the relay, which passes them to the viewers in the browser

The packet types are the same as the Android app:
  1 = encoder settings (width, height, SPS/PPS)   2 = full frame (key)
  3 = difference frame (delta)                    4 = audio (not sent from here)
  6 = status text

Run it like this (see README.md for the full steps):
  python3 host/watchz_host.py --relay 127.0.0.1 --port 8443 \
      --room MYROOM01 --secret s3cret --vtoken v1ewer --source test
"""
import argparse
import os
import platform
import secrets
import socket
import struct
import subprocess
import sys
import time

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

T_CONFIG, T_KEY, T_DELTA, T_STATUS = 1, 2, 3, 6


# --------------------------------------------------------------- H.264 reading
def first_mb_in_slice(nal):
    """Read the first value of the slice header (exp-Golomb). 0 means a new picture."""
    if len(nal) < 2:
        return 0
    data = nal[1:]
    bits = 0
    zeros = 0
    for byte in data:
        for i in range(7, -1, -1):
            bit = (byte >> i) & 1
            bits += 1
            if bit == 0:
                zeros += 1
                if zeros > 32:
                    return 0
            else:
                break
        else:
            continue
        break
    value = 0
    for _ in range(zeros):
        idx = bits
        byte_i, bit_i = idx // 8, 7 - (idx % 8)
        if byte_i >= len(data):
            return 0
        value = (value << 1) | ((data[byte_i] >> bit_i) & 1)
        bits += 1
    return (1 << zeros) - 1 + value


def split_nals(buf):
    """Cut an Annex-B byte stream into NAL units. Returns (list_of_nals, rest)."""
    out = []
    i = 0
    n = len(buf)
    start = -1
    sc_len = 0
    while i + 3 <= n:
        if buf[i] == 0 and buf[i + 1] == 0:
            if buf[i + 2] == 1:
                if start >= 0:
                    out.append(buf[start:i])
                i += 3
                start = i
                sc_len = 3
                continue
            if i + 4 <= n and buf[i + 2] == 0 and buf[i + 3] == 1:
                if start >= 0:
                    out.append(buf[start:i])
                i += 4
                start = i
                sc_len = 4
                continue
        i += 1
    if start < 0:
        return [], b""
    # the last NAL may still be growing: keep it in the buffer
    return out, buf[start - sc_len:]


SC = b"\x00\x00\x00\x01"   # Annex-B start code, put back in front of every NAL


class Frames:
    """Groups NAL units into pictures (access units) the way a decoder expects them.

    The bytes are sent with their start codes, because the browser page reads the
    payload as an Annex-B stream (same as the Android app sends).
    """

    def __init__(self):
        self.cur = []
        self.has_vcl = False

    def push(self, nal):
        """Returns a finished picture (bytes) or None."""
        if not nal:
            return None
        t = nal[0] & 0x1F
        done = None
        if t in (1, 5):                       # slice data: a new picture starts at first_mb 0
            if self.has_vcl and first_mb_in_slice(nal) == 0:
                done = b"".join(self.cur)
                self.cur = []
                self.has_vcl = False
            self.cur.append(SC + nal)
            self.has_vcl = True
        elif t in (7, 8, 9):                  # SPS / PPS / AUD: they belong before the picture
            if self.has_vcl:
                done = b"".join(self.cur)
                self.cur = []
                self.has_vcl = False
            self.cur.append(SC + nal)
        else:
            self.cur.append(SC + nal)
        return done

    def flush(self):
        if self.cur:
            out = b"".join(self.cur)
            self.cur = []
            self.has_vcl = False
            return out
        return None


# ------------------------------------------------------------------- ffmpeg
def capture_command(args):
    """The ffmpeg command for this computer. It prints H.264 to stdout."""
    w, h = args.size.split("x")
    base = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-fflags", "nobuffer"]
    if args.source == "test":
        # -re makes ffmpeg follow the frame rate instead of going as fast as it can
        src = ["-re", "-f", "lavfi", "-i", f"testsrc2=size={w}x{h}:rate={args.fps}"]
    elif platform.system() == "Windows":
        src = ["-f", "gdigrab", "-framerate", str(args.fps), "-i", "desktop"]
    elif platform.system() == "Darwin":
        src = ["-f", "avfoundation", "-framerate", str(args.fps), "-i", args.input or "1:none"]
    else:
        src = ["-f", "x11grab", "-framerate", str(args.fps), "-i", args.input or os.environ.get("DISPLAY", ":0")]
    enc = [
        "-vf", f"scale={w}:{h}",
        "-c:v", "libx264",
        "-preset", "veryfast",
        "-tune", "zerolatency",
        "-profile:v", "baseline",
        "-pix_fmt", "yuv420p",
        "-b:v", args.bitrate,
        "-g", str(max(1, args.fps * 2)),
        "-x264-params", "repeat-headers=1:scenecut=0",
        "-f", "h264", "pipe:1",
    ]
    return base + src + enc


# -------------------------------------------------------------------- relay
class Relay:
    """The sender side of the relay connection (plain TCP, 13-byte header per packet)."""

    def __init__(self, host, port, room, secret, vtoken):
        self.sock = socket.create_connection((host, port), timeout=10)
        hello = f"WZRELAY SEND {room} {secret} {vtoken}\n".encode()
        self.sock.sendall(hello)
        self.sock.settimeout(10)
        reply = self.sock.recv(64)
        if not reply.startswith(b"OK"):
            raise SystemExit("relay refused the sender: " + reply.decode("utf-8", "replace").strip())

    def send(self, t, pts, body):
        self.sock.sendall(struct.pack(">BqI", t, pts, len(body)) + body)


# --------------------------------------------------------------------- main
def main():
    ap = argparse.ArgumentParser(description="watchz screen host (computer -> browser viewers)")
    ap.add_argument("--relay", default="127.0.0.1", help="relay server address")
    ap.add_argument("--port", type=int, default=8443, help="relay sender port")
    ap.add_argument("--room", required=True, help="room name (8-40 letters/digits)")
    ap.add_argument("--secret", required=True, help="sender secret")
    ap.add_argument("--vtoken", required=True, help="viewer token")
    ap.add_argument("--key", default="", help="encryption key, base64url (32 bytes). Empty = no encryption")
    ap.add_argument("--public-host", default="", help="what to print in the viewer link")
    ap.add_argument("--source", default="screen", choices=["screen", "test"], help="screen or a test pattern")
    ap.add_argument("--input", default="", help="ffmpeg input for this system (screen number or device)")
    ap.add_argument("--size", default="1280x720", help="output size, e.g. 1280x720")
    ap.add_argument("--fps", type=int, default=30)
    ap.add_argument("--bitrate", default="2500k")
    args = ap.parse_args()

    key = b""
    if args.key:
        import base64
        pad = "=" * (-len(args.key) % 4)
        key = base64.urlsafe_b64decode(args.key + pad)
        if len(key) != 32:
            raise SystemExit("the key must be 32 bytes")

    if args.public_host:
        link = f"https://{args.public_host}/#{args.room}~{args.vtoken}" + (f"~{args.key}" if args.key else "")
        print("viewer link:", link, flush=True)

    relay = Relay(args.relay, args.port, args.room, args.secret, args.vtoken)
    print("relay: sender connected", flush=True)

    w, h = (int(x) for x in args.size.split("x"))
    proc = subprocess.Popen(capture_command(args), stdout=subprocess.PIPE, bufsize=0)
    print("ffmpeg:", " ".join(capture_command(args)), flush=True)

    aes = AESGCM(key) if key else None
    frames = Frames()
    buf = b""
    sps = b""
    pps = b""
    sent_config = False
    n = 0
    t0 = time.time()

    def payload(data):
        """Encrypt one payload: [iv 12][ciphertext + tag], the same format the page expects."""
        if aes is None:
            return data
        iv = secrets.token_bytes(12)
        return iv + aes.encrypt(iv, data, None)

    try:
        relay.send(T_STATUS, 0, b"live")
        while True:
            # os.read returns what is there right now; read() would wait for the full size
            chunk = os.read(proc.stdout.fileno(), 65536)
            if not chunk:
                break
            buf += chunk
            nals, buf = split_nals(buf)
            for nal in nals:
                ty = nal[0] & 0x1F
                # remember the latest SPS/PPS: repeat-headers=1 puts them before every key frame
                if ty == 7:
                    sps = b"\x00\x00\x00\x01" + nal
                    continue
                if ty == 8:
                    pps = b"\x00\x00\x00\x01" + nal
                    continue
                is_key = ty == 5          # a slice of type 5 is a full (key) picture
                picture = frames.push(nal)
                if not picture:
                    continue
                if is_key and sps and pps:
                    cfg = struct.pack(">ii", w, h) + sps + pps
                    relay.send(T_CONFIG, 0, payload(cfg))
                    sent_config = True
                if is_key and not sent_config:
                    continue
                pts = int((time.time() - t0) * 1_000_000)
                relay.send(T_KEY if is_key else T_DELTA, pts, payload(picture))
                n += 1
                if n % 60 == 0:
                    print(f"{n} frames sent", flush=True)
    except KeyboardInterrupt:
        pass
    finally:
        try:
            relay.send(T_STATUS, 0, b"stopped")
        except Exception:
            pass
        try:
            proc.terminate()
        except Exception:
            pass
        print("stopped after", n, "frames", flush=True)


if __name__ == "__main__":
    main()
