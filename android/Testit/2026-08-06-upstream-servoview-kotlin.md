# Upstream-merge + ServoView Kotlin (6.8.2026)

Livetestiversio fyysiselle arm64-laitteelle. Emulaattorilla (x86_64) testattu: Meilisearch, evästeet (Consent-O-Matic), perusselaus OK ennen emulaattorin kaatumista.

## Repot ja haarat

| Repo | Haara | Commit (työ) |
|---|---|---|
| **Kotisatama** (moottori) | `main` | `52ee5768ff6` — Merge `upstream/main` (~117 committia, Servo **0.5.0**) |
| **Katselin** (APK/UI) | `servoview-kotlin-port` | `959b1f3` — Kotlin-port + `android-sdk-min` catalog |

Paluu edelliseen toimivaan APK-pohjaan Katselinissä: `git checkout main` (checkpoint `dcd8655`).

## Mitä muuttui

### Kotisatama — upstream Servo 0.5.0

- Yhdistetty `upstream/main` (layout, script, constellation, Android JNI `InitOptions` inline, `Size` API).
- **Ei palautettu** forkista poistettuja: `support/android/apk/`, upstream CI-workflows.
- Kotisatama-patchit säilytetty: `ports/servoshell/`, `components/kotisatama/*`, JNI-välilehdet/haku/estotilastot.
- Rust JNI `JNIServo_init` odottaa nyt **litteää init-signatuuria** (ei `ServoOptions`-POJO:ta).

### Katselin — servoview Java → Kotlin

| Tiedosto | Muutos |
|---|---|
| `servoview/.../JNIServo.kt` | Upstream Kotlin + 8 Kotisatama `external fun` |
| `servoview/.../Servo.kt` | Litteä init, `listWebViews()` GL-thread sync (CountDownLatch) |
| `servoview/.../ServoView.kt` | Upstream rakenne + Kotisatama-facade + volume-passthrough |
| `servoapp/.../MainActivity.kt` | Nullability upstreamin `Servo.Client`-callbackeihin |
| `gradle/libs.versions.toml` | `android-sdk-min = "29"` (mach lukee junctionin kautta) |

Poistettu: `JNIServo.java`, `Servo.java`, `ServoView.java`.

### Build-korjaus

Upstream `mach` lukee minSdk:n tiedostosta `support/android/apk/gradle/libs.versions.toml` (Katselin-junction). Ilman `android-sdk-min`-avainta build kaatui: `KeyError: 'android-sdk-min'`.

## APK ladattavaksi

| Kohde | Polku |
|---|---|
| **arm64 (puhelin)** | `android/Testit/releases/Katselin-0.4.0-arm64-20260806.apk` (~176 MB) |
| SHA256 | `0626018B68754A8209D1C955B8C2C8FAFAF6BE12005CFBA5DD44CEB0B3719103` |
| Gradle-kopio | `Kotisatama/target/aarch64-linux-android/checked-release/servoapp.apk` |

Asennus puhelimessa (USB-debug):

```bash
adb install -r android/Testit/releases/Katselin-0.4.0-arm64-20260806.apk
```

Tai kopioi APK puhelimeen (Drive/USB) ja avaa tiedostonhallinnasta.

**Huom:** Käytä **arm64**-APK:ta fyysisellä laitteella. x86_64-APK on vain emulaattorille.

## Rakennus uudelleen (WSL)

```bash
cd ~/Kotisatama/Katselin
./scripts/build-android.sh --skip-bootstrap --skip-tests --target aarch64-linux-android
```

Moottori: `../Kotisatama` (tai `KATSELIN_ENGINE_ROOT`).

## Testattava tällä kierroksella

- [ ] Adblock / estotilastot (alapalkki)
- [ ] Avomeri (`servo:avomeri` / asetukset)
- [ ] Asetukset (Consent-O-Matic, kieli, experimental)
- [ ] Haku (Meilisearch)
- [ ] Välilehdet

## Tunnettuja rajoitteita

- Emulaattori voi kaatua raskaalla kuormalla (5+ välilehteä); fyysisellä laitteella testataan erikseen.
- Kotisatama `main` on 118 committia edellä `origin/main` — pushaa moottori erikseen kun valmis.
