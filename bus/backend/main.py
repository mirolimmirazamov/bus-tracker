import sqlite3, secrets, hashlib, time, json, os, hmac
from fastapi import FastAPI, HTTPException, Header, Depends
from pydantic import BaseModel

app = FastAPI(title="Bus Tracker")
live = {}  # user_id -> joriy holat (xotirada)
waiting = {}  # yo'lovchi id -> kutayotgan joy (xotirada)

def db():
    c = sqlite3.connect("bus.db"); c.row_factory = sqlite3.Row; return c

def h(p, salt=None):
    salt = salt or secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", p.encode(), salt, 200000)
    return salt.hex() + "$" + digest.hex()

def verify_password(password, stored):
    # Supports old installations that used the original fixed-salt format.
    if "$" not in stored:
        legacy = hashlib.pbkdf2_hmac("sha256", password.encode(), b"bus-salt", 100000).hex()
        return hmac.compare_digest(legacy, stored), True
    salt_hex, digest_hex = stored.split("$", 1)
    try:
        actual = hashlib.pbkdf2_hmac("sha256", password.encode(), bytes.fromhex(salt_hex), 200000).hex()
        return hmac.compare_digest(actual, digest_hex), False
    except ValueError:
        return False, False

with db() as c:
    c.executescript("""
    create table if not exists users(id integer primary key autoincrement, username text unique,
        password text, role text, bus_number text default '', token text);
    create table if not exists routes(id integer primary key autoincrement, name text, stops text);""")
    if not c.execute("select 1 from users where role='admin'").fetchone():
        c.execute("insert into users(username,password,role) values('admin',?,'admin')", (h(os.environ.get("BUS_ADMIN_PASSWORD", "admin123")),))

class Cred(BaseModel): username: str; password: str
class DriverIn(Cred): bus_number: str = ""
class Loc(BaseModel): route_id: int; lat: float; lon: float; speed: float = 0; heading: float = 0
class Stop(BaseModel): name: str; lat: float; lon: float
class RouteIn(BaseModel): name: str; stops: list[Stop]

def user(authorization: str = Header(None)):
    t = (authorization or "").replace("Bearer ", "")
    with db() as c: u = c.execute("select * from users where token=? and token is not null", (t,)).fetchone()
    if not u: raise HTTPException(401, "Token yaroqsiz, qayta kiring")
    return dict(u)

def need(*roles):
    def f(u=Depends(user)):
        if u["role"] not in roles: raise HTTPException(403, "Ruxsat yo'q")
        return u
    return f

@app.post("/auth/register")  # faqat yo'lovchi o'zi ro'yxatdan o'ta oladi
def register(b: Cred):
    if len(b.username.strip()) < 3 or len(b.password) < 8:
        raise HTTPException(400, "Login kamida 3, parol kamida 8 belgi")
    try:
        with db() as c: c.execute("insert into users(username,password,role) values(?,?,'passenger')", (b.username.strip(), h(b.password)))
    except sqlite3.IntegrityError: raise HTTPException(400, "Bu login band")
    return {"ok": True}

@app.post("/auth/login")
def login(b: Cred):
    with db() as c:
        u = c.execute("select * from users where username=?", (b.username,)).fetchone()
        if not u: raise HTTPException(401, "Login yoki parol xato")
        valid, legacy = verify_password(b.password, u["password"])
        if not valid: raise HTTPException(401, "Login yoki parol xato")
        t = secrets.token_hex(32)
        if legacy:
            c.execute("update users set password=?, token=? where id=?", (h(b.password), t, u["id"]))
        else:
            c.execute("update users set token=? where id=?", (t, u["id"]))
    return {"token": t, "role": u["role"]}

@app.get("/routes")
def routes(u=Depends(user)):
    with db() as c: rows = c.execute("select * from routes").fetchall()
    return [{"id": r["id"], "name": r["name"], "stops": json.loads(r["stops"])} for r in rows]

@app.get("/buses")
def buses(route_id: int = 0, u=Depends(user)):
    now = time.time()
    return [b for b in live.values() if now - b["ts"] < 60 and (route_id == 0 or b["route_id"] == route_id)]

@app.post("/driver/location")
def location(b: Loc, u=Depends(need("driver"))):
    if not (-90 <= b.lat <= 90 and -180 <= b.lon <= 180) or not (0 <= b.speed <= 40):
        raise HTTPException(400, "Noto'g'ri joylashuv yoki tezlik")
    with db() as c:
        if not c.execute("select 1 from routes where id=?", (b.route_id,)).fetchone():
            raise HTTPException(404, "Marshrut topilmadi")
    live[u["id"]] = {"bus_number": u["bus_number"], "route_id": b.route_id, "lat": b.lat, "lon": b.lon,
                     "speed": round(b.speed * 3.6), "heading": b.heading, "ts": time.time()}
    return {"ok": True}

@app.post("/driver/stop")
def stop(u=Depends(need("driver"))):
    live.pop(u["id"], None); return {"ok": True}

@app.get("/admin/users")
def users(u=Depends(need("admin"))):
    with db() as c: rows = c.execute("select id,username,role,bus_number from users").fetchall()
    return [dict(r) for r in rows]

@app.post("/admin/drivers")
def add_driver(b: DriverIn, u=Depends(need("admin"))):
    if len(b.username.strip()) < 3 or len(b.password) < 8 or not b.bus_number.strip():
        raise HTTPException(400, "Login kamida 3, parol kamida 8 belgi va avtobus raqami talab qilinadi")
    try:
        with db() as c: c.execute("insert into users(username,password,role,bus_number) values(?,?,'driver',?)",
                                  (b.username.strip(), h(b.password), b.bus_number.strip()))
    except sqlite3.IntegrityError: raise HTTPException(400, "Bu login band")
    return {"ok": True}

@app.delete("/admin/users/{uid}")
def del_user(uid: int, u=Depends(need("admin"))):
    with db() as c: c.execute("delete from users where id=? and role!='admin'", (uid,))
    live.pop(uid, None); return {"ok": True}

@app.post("/admin/routes")
def add_route(b: RouteIn, u=Depends(need("admin"))):
    if not b.name.strip() or not b.stops:
        raise HTTPException(400, "Marshrut nomi va kamida bitta bekat kiriting")
    if any(not (-90 <= s.lat <= 90 and -180 <= s.lon <= 180) or not s.name.strip() for s in b.stops):
        raise HTTPException(400, "Bekat nomi yoki koordinatasi noto'g'ri")
    with db() as c: c.execute("insert into routes(name,stops) values(?,?)", (b.name.strip(), json.dumps([s.dict() for s in b.stops])))
    return {"ok": True}

@app.delete("/admin/routes/{rid}")
def del_route(rid: int, u=Depends(need("admin"))):
    with db() as c: c.execute("delete from routes where id=?", (rid,))
    return {"ok": True}

class Wait(BaseModel): route_id: int; lat: float; lon: float

@app.post("/passenger/wait")  # yo'lovchi o'zi turgan joyni belgilaydi
def wait(b: Wait, u=Depends(need("passenger"))):
    if not (-90 <= b.lat <= 90 and -180 <= b.lon <= 180): raise HTTPException(400, "Noto'g'ri nuqta")
    waiting[u["id"]] = {"route_id": b.route_id, "lat": b.lat, "lon": b.lon, "ts": time.time()}
    return {"ok": True}

@app.delete("/passenger/wait")
def unwait(u=Depends(need("passenger"))):
    waiting.pop(u["id"], None); return {"ok": True}

@app.get("/waiting")  # haydovchi kutayotgan yo'lovchilarni ko'radi (ismsiz, faqat joy)
def get_waiting(route_id: int = 0, u=Depends(need("driver", "admin"))):
    now = time.time()
    return [{"route_id": w["route_id"], "lat": w["lat"], "lon": w["lon"]} for w in waiting.values()
            if now - w["ts"] < 900 and (route_id == 0 or w["route_id"] == route_id)]
