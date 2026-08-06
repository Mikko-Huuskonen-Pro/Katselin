# Katselin Android build

Android-sovellus rakennetaan **tästä repossta**. Moottori (Servo/Kotisatama-fork)
rakennetaan erikseen `mach`-työkalulla; Gradle paketoi `libservoshell.so`:n APK:hon.

## Rakenne

```
Katselin/
├── android/
│   ├── apk/                 ← Gradle (servoapp + servoview)
│   ├── Testit/
│   ├── INTEGRAATIO-SUUNNITELMA.md
│   └── fetch-meilisearch.*  ← glibc-binääri (väliaikainen; korvautuu NDK:lla)
├── scripts/build-android.sh ← orkestroija
└── docs/REPO-JAKO-SUUNNITELMA.md
```

## Prerequisites

- **Linux tai macOS** (tai **WSL2** Windowsilla — natiivi Windows-`mach` ei tue Android-crossia)
- Android NDK **r28** (`28.2.13676358`)
- Rust-targetit: `aarch64-linux-android` ja/tai `x86_64-linux-android`
- Sisaruscheckout **Kotisatama** (tai `KATSELIN_ENGINE_ROOT` / `Katselin/engine`-submoduuli)
- Sisaruscheckout **adblock-Katselin** (moottorin path-dep)

## Emulator vs physical device

| Target | Käyttö | APK |
|---|---|---|
| `x86_64-linux-android` | x86_64-emulaattori | `servoapp-x64Release.apk` |
| `aarch64-linux-android` | Fyysinen arm64-laite | `servoapp-arm64Release.apk` |

> arm64-APK x86_64-emulaattorilla kaatuu nykyään `JNIServo.init`-vaiheessa.
> Käytä emulaattorissa x86_64-targetia.

## Engine-polku

Gradle resolvoi moottorin juuren järjestyksessä:

1. `KATSELIN_ENGINE_ROOT`
2. `android/apk/local.properties` → `katselin.engine.root=...`
3. `Katselin/engine` (submoduuli, jos `mach` löytyy)
4. `../Kotisatama` (oletus paikalliselle sisarusasettelulle)

Esimerkki `android/apk/local.properties` (ei gittiin):

```properties
sdk.dir=C:\\Users\\YOU\\AppData\\Local\\Android\\Sdk
# valinnainen:
# katselin.engine.root=C:\\Users\\YOU\\Kotisatama\\Kotisatama
# servo.target.dir=...
```

## Build (WSL2)

```bash
cd ~/Kotisatama/Katselin   # tai /mnt/c/Users/.../Katselin

export ANDROID_SDK_ROOT=~/Android/Sdk
export ANDROID_NDK_ROOT=$ANDROID_SDK_ROOT/ndk/28.2.13676358
export PATH="$ANDROID_SDK_ROOT/platform-tools:$PATH"

# Ensimmäinen kerta: Linux-NDK WSL:ään
./scripts/build-android.sh --install-ndk --target x86_64-linux-android

# Myöhemmät kerrat
./scripts/build-android.sh --skip-bootstrap --target x86_64-linux-android --install --emulator
```

Fyysinen arm64:

```bash
./scripts/build-android.sh --skip-bootstrap --target aarch64-linux-android --install --usb
```

Skripti: resolvoi engine-juuren → whitelist-sync → meilisearch-fetch →
`mach build` enginessä → Gradle assemble → valinnainen `adb install`.

Hyödylliset liput: `--skip-tests`, `--skip-meilisearch`, `--skip-whitelist-sync`.

## Vain Gradle (kun libservoshell.so on jo olemassa)

```bash
cd android/apk
./gradlew :servoapp:assembleArm64Release
# tai
./gradlew :servoapp:assembleX64Release
```

APK-tulosteet:

```
android/apk/servoapp/build/outputs/apk/arm64Release/servoapp-arm64Release.apk
android/apk/servoapp/build/outputs/apk/x64Release/servoapp-x64Release.apk
target/<arch>/checked-release/servoapp.apk   # engine-kopio (Kotisatama)
```

### Livetest-APK (kopio puhelimeen)

Valmiit testipaketit kopioidaan:

```
android/Testit/releases/Katselin-0.4.0-arm64-YYYYMMDD.apk
```

Dokumentaatio kierrokselle: `android/Testit/2026-08-06-upstream-servoview-kotlin.md`.

**Fyysinen laite:** asenna arm64-APK (ei x64-emulaattori-versiota).

## Meilisearch

Viralliset Linux-binäärit eivät käynnisty Androidin bionicissa.
Nykyinen fallback: `seed_search`. Tuotantopolku: NDK-binääri
`libmeilisearch.so` (ks. `Katselin-haku/Docs/ANDROID-PORT-SUUNNITELMA.md`).

## Runtime-env (KotisatamaAssets)

| Muuttuja | Tarkoitus |
|---|---|
| `KOTISATAMA_WHITELIST_PATH` | Whitelist JSON |
| `KOTISATAMA_SEARCH_DOCUMENTS` | Seed-dokumentit |
| `KOTISATAMA_RESOURCES_DIR` | `servo:haku` ym. |
| `KOTISATAMA_MEILISEARCH_BIN` | Binääri (nyt usein epäonnistuu → seed) |
| `KOTISATAMA_MEILISEARCH_DB` | Indeksikanta |
| `KOTISATAMA_CONSENT_SCRIPT` | Consent-O-Matic userscript-polku |
| `KOTISATAMA_CONSENT_MODE` | `required` / `all` / `off` |

## Widget

Työpöytäwidget *Hae satamasta* (`SearchWidgetProvider`) avaa MainActivityn omnibox fokuksessa (`EXTRA_FOCUS_SEARCH`).

## UI (servoapp)

- Omnibox: osoite tai Satama-haku
- Yläpalkki: **Avaa sovelluksessa**
- Alapalkki: **Lokikirja** (siirtyy valikkoon integraatiosuunnitelman mukaan)


## WSL-vinkkejä

- Skriptit pitää olla LF (ei CRLF), muuten bash kaatuu shebangissa.
- PATH: lisää `~/.local/bin` (uv tarvitaan machille), esim. `export PATH="$HOME/.local/bin:$PATH"`.
- Ensimmäinen WSL-ajo käytti vielä engisen omaa `support/android/apk` (V3-siivous myöhemmin).
- Buildilogi: `scripts/android-build-wsl.log` jos olemassa.
