"""Zkouška v emulátoru. Obrazovku ovládá přes ladicí spojení s WebView (jen zkušební sestavení), klepnutí jsou ale skutečná.
Při první chybě skončí a vypíše, co je na obrazovce. Celá má trvat pár minut."""
import base64, io, json, os, re, subprocess, sys, time, urllib.request, xml.etree.ElementTree as ET
import websocket
API = int(sys.argv[1]); PKG = "cz.marek.appforge"; HRA = "cz.chromy.alchymie"; T0 = time.time()


def sh(*a, t=60):
    return subprocess.run(["adb", *a], capture_output=True, timeout=t).stdout


def shell(c, t=60): return sh("shell", c, t=t).decode(errors="replace").replace("\r", "")


def faze(n): urllib.request.urlopen(f"http://127.0.0.1:8099/faze/{n}").read()
def log(): return shell("logcat -d -s AppForge")
def say(*a): print(f"[{time.time() - T0:5.0f} s]", *a, flush=True)


class Page:
    ws = None; pid = ""; n = 0

    def connect(self):
        end = time.time() + 40
        while time.time() < end:
            try:
                self.pid = shell(f"pidof {PKG}").strip()
                sh("forward", "tcp:9333", f"localabstract:webview_devtools_remote_{self.pid}")
                l = [x for x in json.load(urllib.request.urlopen("http://127.0.0.1:9333/json", timeout=5)) if "appforge.local" in x["url"]]
                self.ws = websocket.create_connection(l[0]["webSocketDebuggerUrl"], timeout=15, suppress_origin=True)
                if self.js("document.readyState=='complete' && typeof draw=='function'"): return
            except Exception as e: err = e
            time.sleep(.5)
        raise AssertionError(f"Obrazovka obchodu se neotevřela: {err}")

    def js(self, code):
        self.n += 1
        self.ws.send(json.dumps({"id": self.n, "method": "Runtime.evaluate", "params": {"expression": code, "returnByValue": True, "awaitPromise": True}}))
        while True:
            m = json.loads(self.ws.recv())
            if m.get("id") == self.n:
                r = m["result"]
                if "exceptionDetails" in r: raise AssertionError("Chyba na obrazovce: " + json.dumps(r["exceptionDetails"], ensure_ascii=False)[:600])
                return r["result"].get("value")


P = Page()
# co je navrchu: list zdola, otevřená stránka, jinak hlavní obrazovka
TOP = "(document.querySelector('#sheet.on')||document.querySelector('#pages').lastElementChild||document.body)"
def text(): return P.js(TOP + ".innerText") or ""


def cekej(co, t=15, js=False):
    end = time.time() + t
    while time.time() < end:
        if P.js(co) if js else co in text(): return
        time.sleep(.25)
    raise AssertionError(f"Nedočkal jsem se: {co}")


def klepni(co):
    """Skutečné klepnutí. co = text tlačítka nebo css=…; prvek musí být vidět a nesmí ho nic zakrývat."""
    q = f"[...{TOP}.querySelectorAll({json.dumps(co[4:])})]" if co.startswith("css=") else \
        f"[...{TOP}.querySelectorAll('button,[data-do]')].filter(e=>(e.innerText.trim()||e.getAttribute('aria-label')||'').replace(/\\s+/g,' ')==={json.dumps(co)}||e.getAttribute('aria-label')==={json.dumps(co)})"
    end = time.time() + 12; last = "prvek není"
    while time.time() < end:
        r = P.js(f"""(()=>{{const e={q}[0]; if(!e) return null; const z=e.getBoundingClientRect(); if(z.top<70||z.bottom>innerHeight-10||z.left<0||z.right>innerWidth) e.scrollIntoView({{block:z.top<70||z.bottom>innerHeight-10?'center':'nearest',inline:'center'}});
          const b=e.getBoundingClientRect(), x=b.left+b.width/2, y=b.top+b.height/2, h=document.elementFromPoint(x,y);
          return {{x:x*devicePixelRatio,y:y*devicePixelRatio,ok:!!h&&(e.contains(h)||h.contains(e)&&h!==document.body),kryje:h?h.outerHTML.slice(0,120):'mimo obrazovku',h:innerHeight}}}})()""")
        if r and r["ok"] and r == globals().get("_r"):       # dvakrát na stejném místě, animace doběhla
            globals()["_r"] = None
            shell(f"input tap {int(r['x'])} {int(r['y'])}"); say("klepnutí", co, int(r["x"]), int(r["y"])); return
        globals()["_r"] = r; last = r or last; time.sleep(.2)
    raise AssertionError(f"Nejde klepnout na {co}: {last}")


def start(extra="", cold=False):
    if cold: shell(f"am force-stop {PKG}")
    shell(f"am start -W -n {PKG}/.MainActivity --es base http://10.0.2.2:8099 {extra}"); P.connect()


def napis(t, enter):
    klepni("css=#src"); cekej("document.activeElement.id=='src'", js=True)
    for _ in range(20):                 # až je klávesnice vysunutá, tlačítka musí být pořád vidět nad ní
        if "mInputShown=true" in shell("dumpsys input_method"): break
        time.sleep(.3)
    time.sleep(1)
    P.js("document.querySelector('#src').value=''"); shell(f"input text '{t}'"); cekej(f"document.querySelector('#src').value=={json.dumps(t)}", js=True)
    if enter: shell("input keyevent 66")
    else: klepni("Přidat")


def potvrd(t=90, musi=True):
    """Systémový dotaz na instalaci."""
    end = time.time() + t
    while time.time() < end:
        shell("uiautomator dump /sdcard/u.xml"); x = sh("exec-out", "cat", "/sdcard/u.xml")
        try: nodes = list(ET.fromstring(x).iter("node"))
        except ET.ParseError: nodes = []
        for want in ("update anyway", "update", "install"):
            for n in nodes:
                if "installer" in n.get("package", "") and n.get("text", "").strip().lower() == want:
                    a = list(map(int, re.findall(r"\d+", n.get("bounds")))); shell(f"input tap {(a[0] + a[2]) // 2} {(a[1] + a[3]) // 2}"); say("systém:", want); return True
        if not musi and P.js("!Object.keys(S.jobs).length"): return False
    if musi: raise AssertionError("Systém nenabídl instalaci")
    return False


def snimek(name):
    try:
        from PIL import Image
        im = Image.open(io.BytesIO(sh("exec-out", "screencap", "-p"))).convert("RGB"); im = im.resize((420, im.height * 420 // im.width)); b = io.BytesIO(); im.save(b, "WEBP", quality=60)
        s = base64.b64encode(b.getvalue()).decode()
        for i in range(0, len(s), 8000): print("SNIMEK", f"{API}-{name}", i // 8000, s[i:i + 8000])
    except Exception as e: print("snímek", name, e)


def pad():
    l = shell("logcat -d"); i = l.find("FATAL EXCEPTION")
    if i >= 0 and PKG in l[i:i + 3000]: raise AssertionError("PÁD: " + l[i:i + 2500])


def je(p): return "package:" in shell(f"pm path {p}")
def oznameni(t, s=20):
    end = time.time() + s
    while time.time() < end:
        if t in shell("dumpsys notification --noredact"): return True
        time.sleep(1)
    return False


def zaklad():
    faze(1); start(); cekej("Nejstahovanější"); cekej("Alchymie"); snimek("01-domu")
    start("--es go app/alchymie"); cekej("Nainstalovat"); cekej("1.0.3"); cekej("4,0"); snimek("02-detail")
    klepni("css=[data-do=install]"); potvrd(); cekej("Odinstalovat", 60); assert je(HRA); snimek("03-nainstalovano"); pad()


def aktualizace():
    faze(2); shell("input keyevent 3"); shell(f"cmd jobscheduler run -f {PKG} 7")
    assert oznameni("Nová aplikace: Pokusník"), "Chybí oznámení nové aplikace"
    assert oznameni("Aktualizace: Alchymie 1.0.4"), "Chybí oznámení aktualizace"
    start("--es go moje"); cekej("1.0.3 → 1.0.4"); snimek("04-moje"); klepni("Aktualizovat"); potvrd(musi=API < 31)
    cekej("Všechno je aktuální", 60); cekej("Verze 1.0.4"); snimek("05-aktualni")
    start("--es go app/uplne-nova"); cekej("Pokusník"); cekej("na webu ještě není"); snimek("06-nova"); pad()
    faze(3); klepni("Zpět"); klepni("Zkontrolovat GitHub"); start("--es go moje"); cekej("1.0.4 → 1.0.5", 25)
    klepni("Aktualizovat"); cekej("jiným klíčem", 25); cekej("Odinstalovat starou verzi"); snimek("07-podpis"); assert je(HRA)


def zdroje():
    shell(f"pm uninstall {HRA}"); faze(1); start("--es go domu"); klepni("Nastavení"); cekej("Zdroje"); snimek("08-zdroje")
    klepni("Přidat GitHub"); cekej("Cizí aplikace nikdo nekontroluje")
    napis("a--b", True); cekej("nevypadá jako GitHub"); snimek("09-preklep")
    napis("neexistuje404", True); cekej("neexistuje404"); cekej("Tenhle účet na GitHubu není", 25)
    klepni("Odebrat neexistuje404"); cekej("!document.querySelector('[data-id=neexistuje404]')", js=True)
    klepni("Přidat GitHub"); cekej("Cizí aplikace nikdo nekontroluje"); napis("github.com/jinyautor", False); cekej("JinyAutor", 25); cekej("1 aplikace", 25); snimek("10-pridany")
    assert not oznameni("Nová aplikace: cizi-hra", 1), "Přidaný účet nemá hlásit staré aplikace jako nové"
    klepni("Zpět"); klepni("Hry"); cekej("Všechny zdroje"); klepni("JinyAutor"); cekej("cizi-hra"); assert "Alchymie" not in P.js("document.querySelector('#main').innerText"), "Filtr zdroje nefiltruje"; snimek("11-filtr")
    start("--es go app/JinyAutor/cizi-hra"); cekej("Hra od jiného autora"); klepni("css=[data-do=install]"); potvrd(); cekej("Odinstalovat", 60); assert je(HRA); pad()


def fdroid():
    f = "/tmp/gh/fd/balicek"
    if not os.path.exists(f): print("::warning title=F-Droid::F-Droid nebyl dostupný, jeho zkouška se přeskočila"); return
    pk = open(f).read(); srv = lambda: open("/tmp/server.log").read()
    assert "/fd/" not in srv(), "F-Droid se stahuje, i když je vypnutý"
    start("--es go domu"); klepni("Nastavení"); cekej("Tisíce svobodných"); klepni("css=[data-id=fd_fdroid]"); cekej("S.fd[0].on", js=True)
    t = time.time(); cekej("S.fd[0].n>1000||S.fd[0].err", 150, js=True); assert not P.js("S.fd[0].err"), P.js("S.fd[0].err"); cekej("seznam z"); snimek("12-fdroid")
    say("F-Droid:", P.js("S.fd[0].n"), "aplikací za", round(time.time() - t), "s;", [l[31:] for l in log().splitlines() if "fdroid" in l])
    klepni("Zpět"); klepni("Aplikace"); klepni("F-Droid"); cekej("Nejnovější"); cekej("document.querySelectorAll('#fdl .li').length>=40", js=True); snimek("13-seznam")
    P.js("document.querySelector('#main').scrollTop=1e6"); cekej("document.querySelectorAll('#fdl .li').length>=80", js=True)
    klepni("Hledat"); time.sleep(.5); shell("input text 'calendar'"); cekej("document.querySelectorAll('#fdl .li').length>3", js=True); snimek("14-hledani"); say("stav:", P.js("(()=>{const t=performance.now();for(let i=0;i<5;i++)Android.state();return Math.round((performance.now()-t)/5)})()"), "ms")
    start(f"--es go app/fd:{pk}"); cekej(pk); snimek("15-fdapp"); klepni("css=[data-do=install]"); potvrd(); cekej("Odinstalovat", 60); assert je(pk), "Aplikace z F-Droidu se nenainstalovala"
    start("--es go moje"); cekej("Z F-Droidu"); snimek("16-moje")
    klepni("Nastavení"); klepni("css=[data-id=fd_fdroid]"); cekej("Tisíce svobodných"); klepni("Zpět"); cekej("!document.querySelector('#main').innerText.includes('Z F-Droidu')", js=True); pad()


def nastaveni():
    start("--es go domu"); klepni("Nastavení"); klepni("Světlý"); cekej("shownTheme=='light'", js=True); klepni("Každou hodinu"); cekej("S.set.hours=='1'", js=True)
    cekej("document.querySelector('.chip.on').innerText=='Každou hodinu'", js=True); start("--es go domu", cold=True); cekej("shownTheme=='light'&&S.set.hours=='1'", js=True); snimek("17-svetly")
    klepni("Nastavení"); klepni("Tmavý"); cekej("shownTheme=='dark'", js=True); pad()


def limit():
    faze(4); shell(f"pm clear {PKG}"); prava(); start(); cekej("Alchymie", 30); start("--es go app/alchymie"); cekej("1.0.3"); shell("input keyevent 4"); cekej("Nejstahovanější"); snimek("17-limit"); pad()


def prava():
    shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
    if API >= 33: shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")


def konce():
    """Proč systém ukončil proces obchodu (paměť, aktualizace WebView, pád)."""
    l = [x[:260] for x in shell("logcat -d -b all").splitlines() if re.search(r"(Killing|am_kill|am_proc_died|has died|lowmemory|lmkd|Fatal signal|FATAL|WebViewUpdate|Force stopping|onRenderProcessGone)", x) and re.search(r"appforge|webview|lmkd|lowmem", x, re.I)]
    print("KONCE PROCESŮ:\n" + "\n".join(l[-25:]))
    print(shell("dumpsys activity exit-info " + PKG)[:1800] if API >= 30 else "")


assert b"Success" in sh("install", "-r", "debug.apk", t=180); prava()
for a in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"): shell(f"settings put global {a} 0")
# Služby Google Play se v čerstvém emulátoru samy aktualizují a restartují a systém s nimi ukončí i obchod (DEPENDENCY DIED)
shell("settings put global heads_up_notifications_enabled 0")      # „Zapněte Služby Google Play“ zakrývalo tlačítko Zpět
print(shell("pm disable-user --user 0 com.google.android.gms"), shell("pm disable-user --user 0 com.android.vending")); time.sleep(3)
shell("logcat -c"); casti = [zaklad, aktualizace, zdroje, nastaveni, fdroid, limit]
for f in casti:
    try: f(); say("✔", f.__name__)
    except Exception as e:
        snimek("chyba")
        try: t = text(); st = P.js("JSON.stringify({q:query,tab,stack,busy:S.busy,err:S.error,zdroje:S.sources,fd:S.fd,jobs:S.jobs,shodne:Android.state()===raw})")
        except Exception as x: t = st = str(x)
        m = f"{type(e).__name__} {e} ‖ stav: {st} ‖ obrazovka: {t[:500]}".replace("\n", " ")
        print(f"::error title=API {API} {f.__name__}::{m[:2500]}"); konce(); print(log()[-5000:]); print(shell("logcat -d -s chromium:* AndroidRuntime:E")[-2500:]); sys.exit(1)
konce()
