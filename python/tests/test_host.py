#!/usr/bin/env python3
"""
End-to-end check for the Python side, with no phone and no browser:

   relay.py  <--  watchz_host.py (ffmpeg test pattern)  <--  this test acts as the viewer

The test decrypts what the viewer receives, rebuilds the H.264 stream, decodes it
with ffmpeg and checks the picture is not blank. If this passes, the host, the
packet format, the encryption and the relay all agree with the browser page.
"""
import base64
import os
import secrets
import socket
import struct
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

PORT = 18443
ROOM = "TESTROOM1"
SECRET = "sender-secret"
VTOKEN = "viewer-token"
KEY = secrets.token_bytes(32)
KEY_B64 = base64.urlsafe_b64encode(KEY).decode().rstrip("=")


def wait_port(port, timeout=10):
    end = time.time() + timeout
    while time.time() < end:
        try:
            s = socket.create_connection(("127.0.0.1", port), timeout=1)
            s.close()
            return True
        except OSError:
            time.sleep(0.1)
    return False


def main():
    env = dict(os.environ, WZ_PORT=str(PORT), WZ_WEB_PORT="18080")
    relay = subprocess.Popen([sys.executable, os.path.join(ROOT, "relay", "relay.py")],
                             env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    try:
        if not wait_port(PORT):
            print("FAIL: relay did not start")
            return 1
        host = subprocess.Popen([sys.executable, os.path.join(ROOT, "host", "watchz_host.py"),
                                 "--relay", "127.0.0.1", "--port", str(PORT),
                                 "--room", ROOM, "--secret", SECRET, "--vtoken", VTOKEN,
                                 "--key", KEY_B64, "--source", "test",
                                 "--size", "640x360", "--fps", "15", "--bitrate", "800k"],
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        time.sleep(2.5)

        view = socket.create_connection(("127.0.0.1", PORT), timeout=10)
        view.sendall(f"WZSCR1 {ROOM}~{VTOKEN}\n".encode())
        view.settimeout(15)

        # the relay answers every viewer with one line "OK" before the packets start
        ack = b""
        while not ack.endswith(b"\n") and len(ack) < 16:
            ack += view.recv(1)
        if not ack.startswith(b"OK"):
            print("FAIL: relay did not accept the viewer:", ack)
            return 1

        aes = AESGCM(KEY)
        buf = b""
        stream = bytearray()
        got_cfg = 0
        got_key = 0
        got_delta = 0
        got_status = []
        extra = b""          # SPS/PPS from the config packet, needed to decode the file
        end = time.time() + 12
        while time.time() < end and (got_key == 0 or got_delta < 20):
            try:
                chunk = view.recv(65536)
            except socket.timeout:
                break
            if not chunk:
                break
            buf += chunk
            while len(buf) >= 13:
                t, pts, ln = struct.unpack(">BqI", buf[:13])
                if len(buf) < 13 + ln:
                    break
                body = buf[13:13 + ln]
                buf = buf[13 + ln:]
                if t == 6:
                    got_status.append(body.decode("utf-8", "replace"))
                    continue
                if t in (1, 2, 3):
                    iv, ct = body[:12], body[12:]
                    plain = aes.decrypt(iv, ct, None)
                    if t == 1:
                        got_cfg += 1
                        extra = plain[8:]      # [w 4][h 4][SPS..][PPS..]
                    elif t == 2:
                        got_key += 1
                        stream += plain
                    else:
                        got_delta += 1
                        stream += plain
        view.close()
        host.terminate()
        try:
            host.wait(timeout=5)
        except subprocess.TimeoutExpired:
            host.kill()

        print("config packets:", got_cfg, "| key frames:", got_key, "| delta frames:", got_delta)
        print("status seen:", got_status[:3])
        if not got_cfg or not got_key or got_delta < 5:
            print("FAIL: not enough data arrived")
            return 1

        raw = "/tmp/wz_test.h264"
        open(raw, "wb").write(extra + bytes(stream))
        png = "/tmp/wz_test.png"
        r = subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "h264", "-i", raw,
                            "-frames:v", "1", png], capture_output=True)
        if r.returncode != 0:
            print("FAIL: ffmpeg could not decode the received stream:", r.stderr.decode()[:300])
            return 1
        r2 = subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", png,
                             "-f", "rawvideo", "-pix_fmt", "gray", "-"], capture_output=True)
        px = r2.stdout
        if not px:
            print("FAIL: decoded frame is empty")
            return 1
        lo, hi = min(px), max(px)
        print(f"decoded frame: {len(px)} pixels, darkest {lo}, brightest {hi}")
        if hi - lo < 30:
            print("FAIL: the decoded picture looks blank")
            return 1
        print("PASS: host -> relay -> viewer works, the payload decrypts and the video decodes")
        return 0
    finally:
        relay.terminate()
        try:
            relay.wait(timeout=5)
        except subprocess.TimeoutExpired:
            relay.kill()


if __name__ == "__main__":
    sys.exit(main())
