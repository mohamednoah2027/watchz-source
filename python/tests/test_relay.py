import asyncio, struct, os, sys, time, subprocess, hashlib
PORT=18443
def pkt(t,payload=b"",pts=0): return struct.pack(">BqI",t,pts,len(payload))+payload
async def readpkt(r):
    h=await r.readexactly(13); t,pts,l=struct.unpack(">BqI",h); return t,pts,(await r.readexactly(l) if l else b"")
ROOM="roomabc12345"; SEC="secretsecret1"; VT="viewtok1234"
fails=[]
def check(name,cond,extra=""):
    print(("PASS " if cond else "FAIL ")+name,extra); 
    if not cond: fails.append(name)
async def sender_connect():
    r,w=await asyncio.open_connection("127.0.0.1",PORT)
    w.write(f"WZRELAY SEND {ROOM} {SEC} {VT}\n".encode()); await w.drain()
    check("sender OK", (await r.readline())==b"OK\n"); return r,w
async def viewer(read=True, log=None):
    r,w=await asyncio.open_connection("127.0.0.1",PORT)
    w.write(f"WZSCR1 {ROOM}~{VT}\n".encode()); await w.drain()
    first=await r.readline(); return r,w,first
async def collect(r,store,stop):
    try:
        while True:
            t,pts,p=await readpkt(r); store.append((t,pts,p))
    except Exception: pass
async def main():
    proc=subprocess.Popen([sys.executable,"relay.py"],env={**os.environ,"WZ_PORT":str(PORT)},stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    await asyncio.sleep(0.8)
    sr,sw=await sender_connect()
    keyreqs=[0]
    async def sctl():
        try:
            while True:
                c=await sr.readexactly(1)
                if c==b"K": keyreqs[0]+=1
                elif c==b"V":
                    tid=struct.unpack(">I",await sr.readexactly(4))[0]; asyncio.create_task(vtun(tid))
        except Exception: pass
    voice_got=[]
    async def vtun(tid):
        r,w=await asyncio.open_connection("127.0.0.1",PORT)
        w.write(f"WZRELAY VTUN {ROOM} {SEC} {tid}\n".encode()); await w.drain()
        hello=await r.readline(); voice_got.append(hello)
        w.write(b"HELLO-OK\n"); await w.drain()
        d=await r.readexactly(5); voice_got.append(d)
        w.write(b"back!"); await w.drain()
    asyncio.create_task(sctl())
    sw.write(pkt(1,struct.pack(">II",1280,720)+b"SPSPPS")); sw.write(pkt(6,b"live")); await sw.drain()
    # 7 viewers, #6 never reads
    stores=[[] for _ in range(7)]; vs=[]
    for i in range(7):
        r,w,first=await viewer(); vs.append((r,w))
        check(f"viewer{i} OK",first==b"OK\n")
    # slow viewer: tiny recv buffer, not read
    for i in range(7):
        if i!=6: asyncio.create_task(collect(vs[i][0],stores[i],None))
    # 8th viewer rejected
    r8,w8,f8=await viewer(); check("8th viewer rejected FULL",f8==b"FULL\n")
    # bad token rejected
    rb,wb=await asyncio.open_connection("127.0.0.1",PORT); wb.write(f"WZSCR1 {ROOM}~wrongtoken\n".encode()); await wb.drain()
    check("wrong token closed",(await rb.read(10))==b"")
    await asyncio.sleep(0.3)
    # stream 600 frames at ~30fps, key every 30, 20KB frames (+audio)
    t0=time.time(); lat=[]
    for n in range(600):
        k=(n%30==0)
        payload=n.to_bytes(4,"big")+hashlib.md5(str(n).encode()).digest()+os.urandom(20000)
        sw.write(pkt(2 if k else 3,payload,pts=n)); 
        if n%3==0: sw.write(pkt(4,b"\0"*3528,pts=n))
        await sw.drain(); await asyncio.sleep(0.01)
    await asyncio.sleep(1.0)
    for i in [0,1,2,3,4,5]:
        fr=[s for s in stores[i] if s[0] in (2,3)]
        ok=all(s[2][4:20]==hashlib.md5(str(int.from_bytes(s[2][:4],'big')).encode()).digest() for s in fr)
        check(f"fast viewer{i} got all 600 frames intact",len(fr)==600 and ok,f"n={len(fr)}")
        cfgs=[s for s in stores[i] if s[0]==1]; check(f"viewer{i} got config",len(cfgs)>=1)
    # slow viewer: read now what arrived; ensure it's gated and bounded
    slow=[]
    st=asyncio.create_task(collect(vs[6][0],slow,None)); await asyncio.sleep(1.5)
    fr=[s for s in slow if s[0] in (2,3)]
    check("slow viewer lost frames (dropped, not queued forever)",len(fr)<600,f"n={len(fr)}")
    # after drop, first frame it gets after a gap must be key
    seqs=[int.from_bytes(s[2][:4],'big') for s in fr]; kinds=[s[0] for s in fr]
    okgate=True
    for i in range(1,len(fr)):
        if seqs[i]!=seqs[i-1]+1 and kinds[i]!=2: okgate=False
    check("slow viewer resumes only on key frame after gap",okgate)
    check("relay asked sender for key frames",keyreqs[0]>=2,f"K={keyreqs[0]}")
    # K from a viewer reaches sender
    before=keyreqs[0]; await asyncio.sleep(0.4); vs[0][1].write(b"K"); await vs[0][1].drain(); await asyncio.sleep(0.4)
    check("viewer K forwarded to sender",keyreqs[0]>before)
    # mid-stream joiner gets status+config then waits for key
    for i in (5,4): vs[i][1].close()
    await asyncio.sleep(0.3)
    r,w,f=await viewer(); js=[]; asyncio.create_task(collect(r,js,None))
    sw.write(pkt(3,b"x"*10+b"\0"*10)); await sw.drain(); await asyncio.sleep(0.3)
    types=[s[0] for s in js]
    check("joiner got status then config",types[:2]==[6,1],str(types))
    check("joiner gets no delta before key",3 not in types)
    sw.write(pkt(2,(9999).to_bytes(4,"big")+hashlib.md5(b"9999").digest()+b"k")); await sw.drain(); await asyncio.sleep(0.3)
    check("joiner gets key",2 in [s[0] for s in js])
    # voice tunnel
    vr,vw=await asyncio.open_connection("127.0.0.1",PORT)
    vw.write(f"WOTCHZ-VOICE {ROOM}~{VT}\n".encode()); await vw.drain()
    await asyncio.sleep(0.6)
    vw.write(b"hello"); await vw.drain(); 
    back=await asyncio.wait_for(vr.readexactly(5+9),5) if False else None
    d=await asyncio.wait_for(vr.read(64),5)
    check("voice hello reached sender",voice_got and voice_got[0].startswith(b"WOTCHZ-VOICE"),str(voice_got[:1]))
    check("voice reply from sender reached viewer",b"HELLO-OK" in d or b"back" in d,str(d))
    # sender reconnect: viewers get idle, then live again with config
    sw.close(); await asyncio.sleep(0.5)
    check("viewers see idle on sender drop",any(s[0]==6 and s[2]==b"idle" for s in stores[0]))
    sr,sw=await sender_connect(); asyncio.create_task(sctl.__wrapped__() if hasattr(sctl,'__wrapped__') else asyncio.sleep(0))
    sw.write(pkt(1,struct.pack(">II",576,1280)+b"SPS2")); sw.write(pkt(6,b"live")); await sw.drain(); await asyncio.sleep(0.4)
    check("viewers got new config after sender reconnect",stores[0][-2:] and any(s[0]==1 and s[2][:8]==struct.pack(">II",576,1280) for s in stores[0]))
    # wrong sender secret
    r,w=await asyncio.open_connection("127.0.0.1",PORT); w.write(f"WZRELAY SEND {ROOM} wrongsecret99 {VT}\n".encode()); await w.drain()
    check("sender with wrong secret refused",(await r.read(10))==b"")
    # viewer reconnect works / slot freed
    for i in range(4): vs[i][1].close()
    await asyncio.sleep(0.4)
    r,w,f=await viewer(); check("viewer reconnect after others left",f==b"OK\n")
    # junk / hello timeout
    r,w=await asyncio.open_connection("127.0.0.1",PORT); w.write(b"GET / HTTP/1.1\r\n"); await w.drain()
    check("junk closed",(await asyncio.wait_for(r.read(10),3))==b"")
    t=time.time(); r,w=await asyncio.open_connection("127.0.0.1",PORT)
    check("silent connection dropped by timeout",(await asyncio.wait_for(r.read(10),12))==b"" and time.time()-t<10)
    rss=int(open(f"/proc/{proc.pid}/status").read().split("VmRSS:")[1].split()[0])
    check("relay memory under 80 MB",rss<80000,f"rss={rss}kB")
    proc.terminate()
    print("FAILS:",fails)
asyncio.run(main())
