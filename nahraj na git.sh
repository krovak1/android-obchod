#!/usr/bin/env bash
# Nahraje změny AppForge na GitHub (krovak1/android-obchod). Volitelně s vlastní zprávou: ./"nahraj na git.sh" "popis"
set -e
cd "$(dirname "$0")"
REPO="krovak1/android-obchod"
VER=$(grep -m1 versionName app/build.gradle.kts | sed -E 's/.*"(.+)".*/\1/')
command -v gh >/dev/null && { gh auth status >/dev/null 2>&1 || gh auth login -w -p https; gh auth setup-git >/dev/null 2>&1 || true; }
[ -d .git ] || { git init -q -b main; git config core.autocrlf input; }
git remote get-url origin >/dev/null 2>&1 || git remote add origin "https://github.com/$REPO.git"
# složka rozbalená ze zipu naváže na historii z GitHubu, soubory zůstanou, jak jsou
if ! git rev-parse -q --verify HEAD >/dev/null && git fetch -q origin main 2>/dev/null; then git update-ref refs/heads/main FETCH_HEAD; fi
git add -A
git commit -qm "${1:-AppForge $VER}" || echo "Žádné nové změny."
git push -u origin main || { echo "Na GitHubu jsou novější změny. Nejdřív: git pull --rebase origin main"; exit 1; }
echo "✔ Nahráno: https://github.com/$REPO"
