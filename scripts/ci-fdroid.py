"""Stáhne skutečný seznam F-Droidu a jednu malou aplikaci pro zkoušku v emulátoru. Když F-Droid neodpovídá, zkouška se přeskočí."""
import json, os, sys, urllib.request
D = sys.argv[1]; U = "https://f-droid.org/repo"; os.makedirs(D, exist_ok=True)


def get(p, to):
    with urllib.request.urlopen(urllib.request.Request(U + p, headers={"User-Agent": "AppForge-CI"}), timeout=120) as r, open(D + to, "wb") as f:
        while b := r.read(1 << 20): f.write(b)


get("/entry.jar", "/entry.jar"); get("/entry.json", "/entry.json")
n = json.load(open(D + "/entry.json"))["index"]["name"]; get(n, n)
d = json.load(open(D + n)); best = None
for k, p in d["packages"].items():
    vs = [v for v in p["versions"].values() if not v.get("releaseChannels")]
    if not vs: continue
    v = max(vs, key=lambda v: v["manifest"]["versionCode"]); m = v["manifest"]; u = m.get("usesSdk", {})
    if not v["file"]["name"].endswith(".apk") or m.get("nativecode") or u.get("minSdkVersion", 1) > 28 or u.get("targetSdkVersion", 1) < 30: continue
    if not all("a" <= c.lower() <= "z" or c in "._" for c in k): continue
    if best is None or v["file"]["size"] < best[1]: best = (k, v["file"]["size"], v["file"]["name"])
get(best[2], best[2]); open(D + "/balicek", "w").write(best[0])
print("aplikací", len(d["packages"]), "seznam", os.path.getsize(D + n) // 1000000, "MB, zkušební", best)
