#!/usr/bin/env bash
# Udělá všechno: uloží podpisový klíč do GitHubu, nahraje změny, počká na sestavení a zkoušky a ukáže vydání.
set -euo pipefail
cd "$(dirname "$0")"
REPO="krovak1/android-obchod"
VER=$(grep -m1 versionName app/build.gradle.kts | sed -E 's/.*"(.+)".*/\1/')
TAG="v$VER"
die() { echo; echo "✘ $*"; exit 1; }
command -v gh >/dev/null || die "Chybí GitHub CLI. Fedora: sudo dnf install gh, Windows: winget install GitHub.cli"
gh auth status >/dev/null 2>&1 || gh auth login -w -p https

echo "== 1/3 Podpisový klíč"
K="$HOME/appforge-klic"
if [ ! -s "$K/appforge.jks" ] || [ ! -s "$K/heslo.txt" ]; then
  for d in ../klic klic; do if [ -s "$d/appforge.jks" ]; then mkdir -p "$K"; cp "$d/appforge.jks" "$d/heslo.txt" "$K/"; break; fi; done
fi
if [ ! -s "$K/appforge.jks" ]; then
  Z=$(find "$HOME" -name 'AppForge-podpisovy-klic*.zip' 2>/dev/null | head -1 || true)
  [ -n "$Z" ] || die "Nenašel jsem AppForge-podpisovy-klic.zip. Uložte ho kamkoli do domovské složky a spusťte skript znovu."
  mkdir -p "$K"; unzip -qo "$Z" -d "$K"
fi
chmod 700 "$K"
[ -s "$K/appforge.jks" ] && [ -s "$K/heslo.txt" ] || die "V záloze chybí klíč nebo heslo."
base64 < "$K/appforge.jks" | tr -d '\r\n' | gh secret set KEYSTORE_BASE64 -R "$REPO"
tr -d '\r\n' < "$K/heslo.txt" | gh secret set KEYSTORE_PASSWORD -R "$REPO"
gh secret set KEY_ALIAS -b appforge -R "$REPO"

echo "== 2/3 Nahrávám změny"
bash "./nahraj na git.sh"
if gh release view "$TAG" -R "$REPO" >/dev/null 2>&1; then echo "Vydání $TAG už existuje. Pro nové zvyšte versionName a versionCode v app/build.gradle.kts."; exit 0; fi

echo "== 3/3 Vydání $TAG"
last() { gh run list -R "$REPO" --workflow release.yml --event workflow_dispatch -L 1 --json databaseId --jq '.[0].databaseId // 0'; }
OLD=$(last)
gh workflow run release.yml -R "$REPO" --ref main
ID=$OLD
for _ in $(seq 30); do sleep 3; ID=$(last); [ "$ID" != "$OLD" ] && break; done
[ "$ID" != "$OLD" ] || die "GitHub běh nespustil: https://github.com/$REPO/actions"
echo "Sestavuje se a zkouší. Průběh: https://github.com/$REPO/actions/runs/$ID"
gh run watch "$ID" -R "$REPO" --exit-status --interval 15 >/dev/null || die "Něco selhalo: https://github.com/$REPO/actions/runs/$ID"
echo "✔ Hotovo: https://github.com/$REPO/releases/tag/$TAG"
