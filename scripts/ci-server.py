"""Náhradní GitHub pro zkoušku v emulátoru. Fáze se mění přes /faze/N:
1 první spuštění, 2 vyšla nová verze a úplně nová aplikace, 3 verze podepsaná jiným klíčem, 4 vyčerpaný limit API."""
import hashlib, json, os, re, sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
D = sys.argv[1]
B = "http://10.0.2.2:8099"
faze = 1
APKS = {"v1.0.3": "Alchymie.apk", "v1.0.4": "Alchymie.apk", "v1.0.5": "Alchymie-jiny-klic.apk"}


def rel(repo, tag, date, f):
    b = open(f"{D}/{f}", "rb").read()
    return {"tag_name": tag, "name": tag, "draft": False, "prerelease": False, "published_at": date, "body": "- Zkušební novinka " + tag, "html_url": f"https://github.com/krovak1/{repo}/releases/tag/{tag}",
            "assets": [{"name": f, "size": len(b), "digest": "sha256:" + hashlib.sha256(b).hexdigest(), "download_count": 3, "browser_download_url": f"{B}/web/krovak1/{repo}/releases/download/{tag}/{f}"}]}


def rels(repo):
    if repo == "alchymie":
        l = [rel(repo, "v1.0.3", "2026-12-04T10:00:00Z", APKS["v1.0.3"])]
        if faze >= 2: l.insert(0, rel(repo, "v1.0.4", "2026-12-20T10:00:00Z", APKS["v1.0.4"]))
        if faze >= 3: l.insert(0, rel(repo, "v1.0.5", "2026-12-21T10:00:00Z", APKS["v1.0.5"]))
        return l
    if repo == "uplne-nova" and faze >= 2: return [rel(repo, "v0.1", "2026-12-22T10:00:00Z", "Alchymie.apk")]
    return []


class H(BaseHTTPRequestHandler):
    def log_message(self, *a): print(self.command, self.path, a[1] if len(a) > 1 else "", flush=True)

    def out(self, code, body, typ="application/json"):
        if not isinstance(body, bytes): body = (body if isinstance(body, str) else json.dumps(body)).encode()
        self.send_response(code); self.send_header("Content-Type", typ); self.send_header("Content-Length", str(len(body))); self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("X-RateLimit-Remaining", "0" if faze == 4 else "50"); self.end_headers()
        if self.command != "HEAD": self.wfile.write(body)

    do_HEAD = lambda self: self.do_GET()

    def do_GET(self):
        global faze
        p = self.path.split("?")[0]
        if p.startswith("/faze/"): faze = int(p[6:]); return self.out(200, "ok")
        if p.startswith("/api/") and faze == 4: return self.out(403, {"message": "API rate limit exceeded"})
        if p == "/api/users/krovak1/repos":
            n = ["alchymie", "jen-pro-pc"] + (["uplne-nova"] if faze >= 2 else [])
            return self.out(200, [{"name": x, "description": None, "pushed_at": f"2026-12-2{faze}T00:00:00Z", "fork": False} for x in n])
        if p.lower() == "/api/users/jinyautor/repos":
            return self.out(200, [{"name": "cizi-hra", "owner": {"login": "JinyAutor"}, "description": "Hra od jiného autora.", "topics": ["game"], "pushed_at": "2026-12-20T00:00:00Z", "fork": False}])
        if p == "/api/repos/JinyAutor/cizi-hra/releases":
            r = rel("cizi-hra", "v2.0", "2026-11-01T10:00:00Z", "Alchymie.apk"); a = r["assets"][0]; a["browser_download_url"] = a["browser_download_url"].replace("krovak1", "JinyAutor")
            return self.out(200, [r])
        m = re.match(r"/api/repos/krovak1/([^/]+)/releases", p)
        if m: return self.out(200, rels(m[1]))
        if p == "/api/repos/krovak1/android-obchod/issues":
            return self.out(200, [{"state": "open", "user": {"login": "zkouska"}, "created_at": "2026-12-20T10:00:00Z", "html_url": "x", "body": "Zkušební recenze\nappforge:alchymie:4"}])
        if p.startswith("/fd/") and ".." not in p:
            f = D + p
            return self.out(200, open(f, "rb").read(), "application/octet-stream") if os.path.isfile(f) else self.out(404, "nic")
        if p == "/site/data/apps.js":
            return self.out(200, 'window.APPS = [{"id":"alchymie","name":"Alchymie","tagline":"Česká hra na míchání prvků.","category":"games","platforms":["android"],"color":"#4fd1a5","repos":[{"repo":"alchymie","label":"Android"}],"features":["Objevování prvků"],"iconPath":"assets/icons/x.svg","shots":[],"manual":"manual/a.html"}];')
        if p == "/raw/krovak1/uplne-nova/HEAD/README.md": return self.out(200, "# Pokusník\n\nAplikace, která na webu ještě není.\n\n- Umí všechno\n", "text/plain")
        if p == "/web/krovak1/alchymie/releases.atom":
            return self.out(200, "<feed>" + "".join(f'<entry><updated>{r["published_at"]}</updated><link href="{r["html_url"]}"/><title>{r["name"]}</title><content type="html">x</content></entry>' for r in rels("alchymie")) + "</feed>", "text/xml")
        m = re.match(r"/web/krovak1/alchymie/releases/expanded_assets/(.+)", p)
        if m: return self.out(200, f'<a href="/krovak1/alchymie/releases/download/{m[1]}/{APKS[m[1]]}">', "text/html")
        m = re.match(r"/web/(?:krovak1|JinyAutor)/[^/]+/releases/download/[^/]+/([A-Za-z.-]+)$", p)
        if m and os.path.exists(f"{D}/{m[1]}"): return self.out(200, open(f"{D}/{m[1]}", "rb").read(), "application/octet-stream")
        self.out(404, "nic")


ThreadingHTTPServer(("0.0.0.0", 8099), H).serve_forever()
