# AppForge

Vlastní obchod pro Android s aplikacemi z [github.com/krovak1](https://github.com/krovak1). Instaluje je, hlídá aktualizace a sám najde i úplně nové. Android 8 a novější.

**Stažení:** [poslední vydání](https://github.com/krovak1/android-obchod/releases/latest). Dál se AppForge aktualizuje sám ze sebe.

## Další GitHub účty

Nastavení → Zdroje → Přidat GitHub: jméno účtu (`jmeno`), odkaz, nebo jeden repozitář (`jmeno/repozitar`). U cizího účtu se prochází 60 naposledy měněných repozitářů. Cizí aplikace nikdo nekontroluje, přidávejte jen autory, kterým věříte.

## F-Droid

Nastavení → Zdroje → Povolit F-Droid, případně IzzyOnDroid. Dokud jsou vypnuté, nic se z nich nestahuje. Seznam aplikací se po zapnutí stáhne hned, pak nejvýš dvakrát denně a jen přes Wi-Fi. Obchod ověřuje podpis seznamu i otisk každého souboru. Aplikací z Google Play a s jiným podpisem se nedotýká.

## Odkud bere data

- **Aplikace a verze:** projde všechny veřejné repozitáře. Kde je ve vydání (Release) soubor `.apk`, tam je aplikace. Do obchodu se nic nepřidává ručně.
- **Popisy, ikony a obrázky:** z webu [krovak1.github.io](https://krovak1.github.io). Aplikace, která na webu ještě není, dostane popis a obrázky ze svého README.
- **Co je nového:** z `CHANGELOG.md` v repozitáři (oddíl `## verze`), jinak z textu vydání.
- **Hodnocení:** otevřená [issues](https://github.com/krovak1/android-obchod/issues) v tomto repozitáři. Nevhodné hodnocení z obchodu zmizí, když issue zavřete.
- **Doplňky:** [katalog.json](katalog.json) (dětské aplikace, další obrázky, skryté repozitáře). Úprava na GitHubu platí hned, bez nové verze.

GitHub bez přihlášení povoluje 60 dotazů za hodinu. AppForge se proto ptá jen na repozitáře, které se změnily, a po vyčerpání limitu čte webové stránky vydání.

## Vydání nové verze

1. V `app/build.gradle.kts` zvyšte `versionName` i `versionCode` a dopište `CHANGELOG.md`.
2. Spusťte `./vse.sh` (Windows `vse.bat`), nebo změny jen nahrajte do `main`. GitHub Actions udělá testy, zkoušku v emulátoru a vydání.

## Podpisový klíč

Všechny verze musí být podepsané stejným klíčem, jinak je telefon nepřepíše. Klíč je v tajných proměnných `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD` a `KEY_ALIAS` (Settings → Secrets and variables → Actions). Do repozitáře nepatří, zálohu mějte jinde.
