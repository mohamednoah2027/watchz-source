import asyncio,struct,sys,os,base64,time
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
ROOM,SEC,VT="roomabc12345","secretsecret1","viewtok1234"
KEY=bytes(range(16)); ENC=len(sys.argv)>1 and sys.argv[1]=="enc"
data=open("t.h264","rb").read()
import re
pos=[m.start() for m in re.finditer(b"\x00\x00\x01",data)]
nal=[]
for i,p in enumerate(pos):
    s=p; e=pos[i+1] if i+1<len(pos) else len(data)
    chunk=data[s:e].rstrip(b"\x00") if i+1<len(pos) else data[s:e]
    nal.append(chunk)
def t(c): return c[3]&31
aus=[];cur=[]
for c in nal:
    ty=t(c)
    if ty in (1,5) and c[4]&0x80 or ty in(7,):
        if cur and (ty==7 or any(t(x) in(1,5) for x in cur)): aus.append(cur);cur=[]
    cur.append(c)
aus.append(cur)
sps=[c for c in aus[0] if t(c)==7][0];pps=[c for c in aus[0] if t(c)==8][0]
def enc(p):
    if not ENC: return p
    n=os.urandom(12); return n+AESGCM(KEY).encrypt(n,p,None)
def pkt(ty,p,pts=0): return struct.pack(">BqI",ty,pts,len(p))+p
async def main():
    r,w=await asyncio.open_connection("127.0.0.1",18443)
    w.write(f"WZRELAY SEND {ROOM} {SEC} {VT}\n".encode()); await w.drain(); await r.readline()
    ks=[0]
    async def ctl():
        try:
            while True:
                c=await r.readexactly(1)
                if c==b"K": ks[0]+=1; print("K request",flush=True)
        except Exception: pass
    asyncio.create_task(ctl())
    w.write(pkt(1,enc(struct.pack(">ii",576,1280)+sps+pps))+pkt(6,b"live")); await w.drain()
    n=0
    while True:
        for au in aus:
            key=any(t(c)==5 for c in au)
            body=b"".join(c for c in au if t(c) in (1,5)) if not key else b"".join(au)
            w.write(pkt(2 if key else 3,enc(body),n*33333))
            if n%2==0: w.write(pkt(4,enc(b"\x00\x10"*1764),n*33333))
            n+=1; await w.drain(); await asyncio.sleep(1/30)
asyncio.run(main())
