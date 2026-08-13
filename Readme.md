# Katselin

Suljetun lähdekoodin tuoteselain. **Tämä repo** = Android-shell, APK, orkestrointi
ja asset-bundlaus. **Moottori** elää erillisessä Servo-forkissa (`../Kotisatama`).

Kanoninen ekosysteemikartta (moottorirepossa):
[`Kotisatama/docs/EKOSYSTEEMI.md`](../Kotisatama/docs/EKOSYSTEEMI.md).

---

## Ekosysteemi — mitä on missäkin

```
Kotisatama/                          ← sisaruscheckout-juuri
├── Kotisatama/                      ← MOOTTORI (Servo-forkki)
├── Katselin/                        ← TÄMÄ REPO (suljettu tuote)
├── Avomeri/                         ← avoin sisartuote
├── adblock-Katselin/                ← mainosten-/seurannanesto (path-dep moottorista)
├── Katselin-haku/                   ← Meilisearch Androidille
├── Katselin-Consent-O-Matic/        ← eväste-esto (JS)
├── Kotisataman-suljetut-osat/       ← valkoiset sivut, daemonit, vanha Varustamo
├── Varustamo/                       ← uusi Varustamo (ei vielä integroitu)
└── Katselin.fi/                     ← katselin.fi -sivusto
```

| Repo | Rooli | Avoimuus | Katselimen suhde |
|------|-------|----------|------------------|
| **Kotisatama** | Servo-forkki: renderöinti, whitelist, haku-client, content-blocking, JNI | Avoin (MPL) | Build kutsuu `mach`-buildia |
| **Katselin** (tämä) | Android APK, Gradle, Kotlin UI, sync-skriptit | Suljettu | — |
| **Avomeri** | Avoimen verkon Android-selain | Avoin (MPL) | Sama moottori; alustakorjaukset ensin Avomeriin |
| **adblock-Katselin** | Brave adblock-rust -forkki | Avoin (MPL) | Moottorin `content-blocking` → molemmat selaimet |
| **Katselin-haku** | Meilisearch Android-portti | Avoin | Bundlataan tähän APK:han |
| **Katselin-Consent-O-Matic** | Evästebannerien automatiikka | Avoin | JS-asset APK:ssa |
| **Kotisataman-suljetut-osat** | Valkoiset sivut, Pulloposti, Missä olen, vanha Varustamo | Suljettu | Sync → APK assets |
| **Varustamo** | Uusi Freenet-pohjainen sovellusvarasto | (oma repo) | **Ei vielä integroitu** |
| **Katselin.fi** | Julkinen sivusto | Julkinen | Ei build-riippuvuus |

### Nimien kaksi merkitystä

| Nimi | Merkitys A | Merkitys B |
|------|------------|------------|
| **Kotisatama** | Moottorirepo (`../Kotisatama`) | UI-käsite: turvallinen satama / etusivu |
| **Avomeri** | Avoin tuoteselain (`../Avomeri`) | Selaustila Katselimessa (whitelistin ulkopuolella) |
| **Varustamo** | Moottoricrate + vanha suljettu osa | Uusi Freenet-repo — ei vielä kiinni |

### Missä koodi elää

| Muutos | Repo |
|--------|------|
| Kotlin/Java UI, Gradle, manifest, res | **tämä** (`android/apk/`) |
| Rust embedder-hookit, JNI, whitelist/search/adblock-adapter | `../Kotisatama` |
| Filter-list / adblock-crate | `../adblock-Katselin` |
| Meilisearch NDK | `../Katselin-haku` |
| Eväste-JS | `../Katselin-Consent-O-Matic` |
| Tuotannon whitelist / offline-wiki | `../Kotisataman-suljetut-osat` |

**Parimuutokset (JNI + Kotlin):** ensin moottori-PR, sitten UI-PR tässä repossa.

GitHub-linkit:

- Moottori: https://github.com/Mikko-Huuskonen-Pro/Kotisatama
- Hakukonemoottori: https://github.com/Mikko-Huuskonen-Pro/Katselin-haku
- Seurannanestot: https://github.com/Mikko-Huuskonen-Pro/adblock-Katselin
- Evästeiden estot: https://github.com/Mikko-Huuskonen-Pro/Katselin-Consent-O-Matic
- Nettisivut: https://github.com/Mikko-Huuskonen-Pro/Katselin.fi

---

## Android

Selaan joka päivä kännykkää, joten teen ensin itselleni täydellisen selaimen, sitten muille.
**Android-rakentaminen on tässä repossa** (`android/apk`, `scripts/build-android.sh`).

Ohjeet: [android/README.md](android/README.md)  
Repojako: [docs/REPO-JAKO-SUUNNITELMA.md](docs/REPO-JAKO-SUUNNITELMA.md)  
Agenttiohjeet: [AGENT.md](AGENT.md)

```bash
# WSL2, Katselin-juuresta (sisaruscheckout ../Kotisatama vaaditaan):
./scripts/build-android.sh --skip-bootstrap --target x86_64-linux-android --install --emulator
```
