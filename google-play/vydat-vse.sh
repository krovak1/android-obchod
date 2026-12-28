#!/usr/bin/env bash
# Bez argumentu pouze zkontroluje připravenost, nic nevydá.
set -euo pipefail
apps=(alchymie android-obchod audioforge-android casovaosa-android farma-zvirat kinosal-android lomnice matematikanek mazlicek mujdoom newsforge pruvodka-android tiskanek tvwatch-android zahrada)
cil=${1:-kontrola}
case "$cil" in
  kontrola|github|internal|alpha|production) ;;
  *) echo "Použití: bash vydat-vse.sh [kontrola|github|internal|alpha|production]"; exit 2 ;;
esac
[[ "$(gh api user -q .login)" == krovak1 ]] || { echo "Přihlas se v gh jako krovak1"; exit 1; }
for n in "${apps[@]}"; do
  repo=krovak1/$n
  state=$(gh api "repos/$repo/actions/workflows/vydat-android.yml" -q .state)
  [[ $state == active ]] || { echo "$repo nemá aktivní vydávání"; exit 1; }
  busy=$(gh run list -R "$repo" -w vydat-android.yml --json status --jq '.[] | select(.status!="completed") | .status')
  [[ -z "$busy" ]] || { echo "$repo už vydává, počkej na dokončení."; exit 1; }
  if [[ $cil != github && $cil != kontrola ]]; then
    names=$(gh secret list -R "$repo" --json name --jq '.[].name')
    grep -qx PLAY_SERVICE_ACCOUNT <<< "$names" || { echo "V $repo chybí PLAY_SERVICE_ACCOUNT."; exit 1; }
  fi
  echo "$repo OK"
done
if [[ $cil == kontrola ]]; then echo "Kontrola workflow dokončena. Nic se nevydalo."; exit 0; fi
failed=()
for n in "${apps[@]}"; do
  echo "https://github.com/krovak1/$n/actions/workflows/vydat-android.yml"
  gh workflow run vydat-android.yml -R "krovak1/$n" --ref main -f cil="$cil" || failed+=("$n")
done
if (( ${#failed[@]} )); then
  echo "Ověř stav těchto front v Actions: ${failed[*]}. Neopakuj celou sadu."
  exit 1
fi
echo "Požadavky odeslány. Výsledky ověř v Actions u jednotlivých aplikací."
