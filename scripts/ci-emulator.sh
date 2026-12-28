#!/usr/bin/env bash
# Zkouška v emulátoru: seznam, opravdová instalace, aktualizace, nová aplikace, jiný podpis, limit API.
API=$1; PKG=cz.marek.appforge; HRA=cz.chromy.alchymie; FAILED=0; mkdir -p shots
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "shots/$1.xml" >/dev/null 2>&1; }
text() { python3 scripts/ci_ui.py texts "shots/$1.xml"; }
shot() {
  adb exec-out screencap -p > "shots/$1.png" 2>/dev/null; ui "$1"; echo "OBRAZOVKA $1: $(text "$1")"
  python3 - "$1" "$API" <<'P'
import base64, io, sys
from PIL import Image
im = Image.open(f"shots/{sys.argv[1]}.png").convert("RGB"); im = im.resize((420, im.height * 420 // im.width)); b = io.BytesIO(); im.save(b, "WEBP", quality=60)
s = base64.b64encode(b.getvalue()).decode()
for i in range(0, len(s), 8000): print("SNIMEK", f"{sys.argv[2]}-{sys.argv[1]}", i // 8000, s[i:i + 8000])
P
}
fail() { echo "::error title=API $API: $1::$(echo "$2" | tr '\n' ' ' | cut -c1-900)"; FAILED=1; }
has() { local n; for n in 1 2 3 4 5 6; do text "$1" | grep -qF "$2" && return 0; sleep 3; ui "$1"; done; fail "Na obrazovce $1 chybí: $2" "$(text "$1")"; return 1; }
tap() { local xy n; for n in 1 2 3 4 5; do xy=$(python3 scripts/ci_ui.py find "shots/$2.xml" "$1" "$3"); [ -n "$xy" ] && { adb shell input tap $xy; return 0; }; sleep 3; ui "$2"; done; fail "Nenalezeno: $1" "$2: $(text "$2")"; return 1; }
crash() { local f; f=$(adb logcat -d | grep -A 40 "FATAL EXCEPTION" | head -80); if echo "$f" | grep -q "$PKG"; then fail "PÁD: $1" "$(echo "$f" | grep -E 'Caused by|Exception|Error|at cz\.marek' | awk '!s[$0]++' | head -14)"; fi; adb shell pidof $PKG >/dev/null || fail "Aplikace neběží: $1" ""; }
start() { adb shell "am start -W -n $PKG/.MainActivity --es base http://10.0.2.2:8099 ${1:-}" >/dev/null; sleep "${2:-8}"; }
faze() { curl -s "http://127.0.0.1:8099/faze/$1" >/dev/null; }
# systémový dotaz na instalaci
potvrd() { local n xy t; for n in $(seq 12); do ui sys; t=$(text sys); for b in "Update anyway" "Update" "Install"; do xy=$(python3 - "$b" <<'P'
import re, sys, xml.etree.ElementTree as E
try: r = E.parse("shots/sys.xml").getroot()
except Exception: sys.exit()
for n in r.iter("node"):
    if "installer" in (n.get("package") or "") and (n.get("text") or "").strip().lower() == sys.argv[1].lower():
        a = list(map(int, re.findall(r"\d+", n.get("bounds")))); print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2); break
P
); [ -n "$xy" ] && { echo "SYSTÉM: $t → $b"; adb shell input tap $xy; return 0; }; done; sleep 2; done; echo "SYSTÉM se neptal: $t"; return 1; }
# počká, až text z obrazovky zmizí
bez() { local n; for n in 1 2 3 4 5 6 7 8; do ui "$1"; text "$1" | grep -qF "$2" || return 0; sleep 2; done; fail "Na obrazovce $1 zůstalo: $2" "$(text "$1")"; return 1; }
je() { local n; for n in $(seq 15); do adb shell pm path $HRA 2>/dev/null | grep -q package && return 0; sleep 2; done; return 1; }

adb install -r debug.apk || { fail "Instalace obchodu" ""; exit 1; }
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
[ "$API" -ge 33 ] && adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb logcat -c; faze 1

start "" 14; crash "první spuštění"; shot 01-domu; has 01-domu "Alchymie"; has 01-domu "Domů"
start "--es go app/alchymie" 4; shot 02-detail; has 02-detail "Nainstalovat"; has 02-detail "1.0.3"; has 02-detail "4,0"
tap "Nainstalovat" 02-detail; potvrd || fail "Systém nenabídl instalaci" "$(adb logcat -d -s AppForge | tail -5)"
je || fail "Hra se nenainstalovala" "$(adb logcat -d -s AppForge | tail -8)"
sleep 4; shot 03-nainstalovano; has 03-nainstalovano "Otevřít"; has 03-nainstalovano "Odinstalovat"; crash "instalace"

# vyšla nová verze a na GitHubu přibyla úplně nová aplikace; zjistí se to samo na pozadí
faze 2; adb shell input keyevent 3; sleep 2
adb shell cmd jobscheduler run -f $PKG 7; sleep 14; crash "kontrola na pozadí"
N=$(adb shell dumpsys notification --noredact | tr -d '\r'); echo "$N" | grep -E "android.title=|tickerText" | sort -u | head
echo "$N" | grep -q "Nová aplikace: Pokusník" || fail "Chybí oznámení nové aplikace" "$(adb logcat -d -s AppForge | tail -8)"
echo "$N" | grep -q "Aktualizace: Alchymie 1.0.4" || fail "Chybí oznámení aktualizace" "$(adb logcat -d -s AppForge | tail -8)"
start "--es go moje" 5; shot 04-moje; has 04-moje "1.0.3 → 1.0.4"
tap "Aktualizovat" 04-moje; [ "$API" -lt 31 ] && potvrd
sleep 9; [ "$API" -ge 31 ] && ui sys && text sys | grep -qi "update this app" && { echo "Android $API se ptal i na tichou aktualizaci"; potvrd; sleep 6; }
shot 05-aktualni; has 05-aktualni "Všechno je aktuální"; has 05-aktualni "Verze 1.0.4"
start "--es go app/uplne-nova" 4; shot 06-nova; has 06-nova "Pokusník"; has 06-nova "na webu ještě není"

# verze podepsaná jiným klíčem: srozumitelná chyba, stará verze zůstane
faze 3; tap "Zpět" 06-nova; sleep 2; ui 07; tap "Zkontrolovat GitHub" 07; sleep 9; start "--es go moje" 4; shot 07; has 07 "1.0.4 → 1.0.5"
tap "Aktualizovat" 07; sleep 8; shot 08-podpis; has 08-podpis "jiným klíčem"; has 08-podpis "Odinstalovat starou verzi"

# další GitHub účet: překlep, neexistující účet, přidání, instalace z něj, odebrání
napis() {   # text, čekání, enter|klepnout
  local xy; ui src; xy=$(python3 scripts/ci_ui.py edit shots/src.xml); [ -n "$xy" ] || { fail "Chybí políčko pro GitHub" "$(python3 scripts/ci_ui.py layout shots/src.xml)"; return 1; }
  adb shell input tap $xy; sleep 2; adb shell input keyevent $(printf '67 %.0s' $(seq 30)) $(printf '112 %.0s' $(seq 30)); adb shell input text "$1"; sleep 2; ui src
  echo "POLÍČKO $xy, tlačítko $(python3 scripts/ci_ui.py find shots/src.xml Přidat last), klávesnice: $(adb shell dumpsys input_method | grep -o 'mInputShown=[a-z]*' | head -1)"
  if [ "$3" = enter ]; then adb shell input keyevent 66; else tap "Přidat" src last; fi; sleep "${2:-2}"
}
adb shell pm uninstall $HRA >/dev/null; faze 1; tap "Domů" 08-podpis; sleep 2; ui 10; tap "Nastavení" 10; sleep 2; shot 10-zdroje; has 10-zdroje "Zdroje"; tap "Přidat GitHub" 10-zdroje; sleep 3
napis "a--b" 2 enter; shot 11-preklep; has 11-preklep "nevypadá jako GitHub"
napis "neexistuje404" 9 enter; ui 12; has 12 "Tenhle účet na GitHubu není"
tap "Odebrat neexistuje404" 12; sleep 4; bez 12 "Odebrat neexistuje404"
sleep 2; ui 12; tap "Přidat GitHub" 12; sleep 4; napis "github.com/jinyautor" 10 klepnout; shot 13-pridany; has 13-pridany "JinyAutor"; has 13-pridany "Odebrat JinyAutor"
N=$(adb shell dumpsys notification --noredact); echo "$N" | grep -q "Nová aplikace: cizi-hra" && fail "Přidaný účet nemá hlásit staré aplikace jako nové" ""
start "--es go app/JinyAutor/cizi-hra" 5; shot 14-cizi; has 14-cizi "Hra od jiného autora"; has 14-cizi "JinyAutor"
tap "Nainstalovat" 14-cizi; potvrd || fail "Instalace z cizího účtu" "$(adb logcat -d -s AppForge | tail -8)"
je || fail "Cizí hra se nenainstalovala" "$(adb logcat -d -s AppForge | tail -8)"; sleep 4; shot 15-cizi; has 15-cizi "Odinstalovat"; crash "cizí účet"

# skutečný seznam F-Droidu: výchozí stav vypnuto, zapnutí, podpis, instalace, vypnutí
if [ -s /tmp/gh/fd/balicek ]; then
  FP=$(cat /tmp/gh/fd/balicek); echo "F-Droid: $FP"
  grep -q "/fd/" /tmp/server.log && fail "F-Droid se stahuje, i když je vypnutý" "$(grep /fd/ /tmp/server.log | head -3)"
  start "--es go domu" 3; ui 16; tap "Nastavení" 16; sleep 3; ui 16; tap "Odebrat JinyAutor" 16; sleep 4; bez 16 "Odebrat JinyAutor"
  tap "Povolit F-Droid" 16; for n in $(seq 40); do sleep 4; ui 16; text 16 | grep -q "seznam z" && break; done
  shot 16-fdroid; has 16-fdroid "seznam z"; adb logcat -d -s AppForge | grep fdroid; crash "F-Droid"
  start "--es go app/fd:$FP" 5; shot 17-fdapp; has 17-fdapp "$FP"; tap "Nainstalovat" 17-fdapp; potvrd || fail "Instalace z F-Droidu" "$(adb logcat -d -s AppForge | tail -8)"
  sleep 12; shot 18-fdapp; has 18-fdapp "Odinstalovat"; adb shell pm path "$FP" | grep -q package || fail "Aplikace z F-Droidu se nenainstalovala" "$(adb logcat -d -s AppForge | tail -8)"
  start "--es go moje" 4; shot 19-moje; has 19-moje "Z F-Droidu"
  ui 20; tap "Aplikace" 20; sleep 4; shot 20-filtr; has 20-filtr "Všechny zdroje"; tap "F-Droid" 20-filtr; sleep 3; shot 21-filtr; has 21-filtr "Nejnovější"
  tap "Nastavení" 21-filtr; sleep 3; ui 22; tap "Povolit F-Droid" 22; sleep 5; shot 22-vypnuto; has 22-vypnuto "Tisíce svobodných"; bez 22-vypnuto "seznam z"; crash "vypnutí F-Droidu"
else echo "::warning title=API $API::F-Droid nebyl dostupný, jeho zkouška se přeskočila"; fi

# čistý obchod při vyčerpaném limitu API: čte webové stránky vydání
faze 4; adb shell pm clear $PKG >/dev/null; [ "$API" -ge 33 ] && adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
start "" 16; shot 09-limit; has 09-limit "Alchymie"; crash "limit"
adb shell input tap 10 10; start "--es go app/alchymie" 3; adb shell input keyevent 4; sleep 2; crash "zpět"

adb logcat -d -s AppForge | tail -60
exit $FAILED
