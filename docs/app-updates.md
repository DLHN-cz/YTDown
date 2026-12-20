# Aktualizace YTDown z GitHubu

Aplikace kontroluje poslední stabilní vydání při spuštění a ručně přes Nastavení →
Zkontrolovat aktualizaci aplikace. Nabídne stažení a systémovou instalaci novějšího
APK. Android může nejprve požádat o povolení instalací z YTDown. Po návratu z
nastavení pokračuje instalace; uživatel ji vždy potvrzuje v Androidu.

Stažené APK se kontroluje podle velikosti, SHA-256, package ID, rostoucího
versionCode a shodného podpisového certifikátu. Neúspěšné automatické kontroly
(například offline nebo omezení GitHub API) neblokují spuštění. Ruční kontrola
zobrazí chybu. Stahování APK probíhá při otevřené aplikaci; po jejím ukončení nebo
změně konfigurace se musí spustit znovu. Během stahování videa nelze zahájit update.

## Jednorázové nastavení podpisu

Dřívější vydání byla debug APK. Workflow neukládalo debug keystore a každý čistý
runner může vytvořit jiný klíč. Nový release musí vždy používat stejný soukromý klíč.
**Při přechodu z debug APK na první podepsanou release verzi bude nutná odinstalace
staré aplikace. Tím se smaže nastavení a historie aplikace; videa v galerii zůstanou.**
Další aktualizace už probíhají nad stávající aplikací a zachovají její data.

Na důvěryhodném počítači s JDK vytvořte klíč (heslo zadejte až do výzvy; není
součástí příkazu):

```sh
keytool -genkeypair -keystore ytdown.p12 -storetype PKCS12 -alias ytdown -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=MidDle YTDown"
```

Soubor `ytdown.p12` a heslo bezpečně zálohujte. Nikdy je necommitujte ani nenahrávejte
do Releases nebo do chatu. V Settings → Secrets and variables → Actions repozitáře
DLHN-cz/YTDown nastavte dvě repository secrets:

| Název | Hodnota |
| --- | --- |
| `YTDOWN_KEYSTORE_BASE64` | Base64 celého souboru `ytdown.p12` |
| `YTDOWN_STORE_PASSWORD` | Zvolené heslo ke keystore |

Base64 lze zkopírovat do schránky ve Windows PowerShellu:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\ytdown.p12))) | Set-Clipboard
```

Po nastavení secrets sloučte PR nebo spusťte Actions → Build and publish APK → Run
workflow. Výstupem je `app-release.apk` a `ytdown-update.json`. Bez podpisového klíče
workflow záměrně nevydá nekompatibilní APK.

## Verze a vydání

`versionName` v app/build.gradle je uživatelská verze. `versionCode` je automaticky
100000 + GitHub run number stejného workflow, takže roste i mezi dvěma buildy stejné
verze. Workflow neměňte za nový workflow s resetovaným číslováním bez úpravy offsetu.
Lokální build používá jako výchozí run number 11; distribuujte vydání vytvořená CI.

Klient používá GitHub API /repos/DLHN-cz/YTDown/releases/latest, v něm najde
`ytdown-update.json` a z téhož vydání stáhne pojmenované APK. Manifest obsahuje
applicationId, versionName, versionCode, apkName, size a sha256. Manifest bez
novějšího versionCode nevyvolá nabídku. Starší vydání bez manifestu se považují za
vydání bez dostupné automatické aktualizace.

## Ověření na zařízení

1. Nainstalovat podepsanou release verzi; ověřit CZ i EN texty v nastavení.
2. Vydat druhý build se stejným klíčem. Ruční i startovní kontrola musí nabídnout update.
3. Stáhnout APK, povolit instalace z YTDown a vrátit se do aplikace. Potvrdit instalaci.
4. Ověřit vyšší versionCode a zachované nastavení i historii.
5. Ověřit zrušení nabídky, zamítnutí oprávnění, režim offline a odmítnutí APK
   s odlišným podpisem. Nepoužívat jiný klíč pro skutečná vydání.
