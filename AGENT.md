# AGENT.md — Katselin päärepo

Tämä repo on Katselin-selaimen **päärepo**: Android-sovellus, orkestrointi ja dokumentaatio.
Moottori elää erillisessä forkissa; älä kloonaa Servoa tähän uudelleen ilman tarvetta.

Lue ennen muutoksia myös:
- `docs/REPO-JAKO-SUUNNITELMA.md`
- `android/INTEGRAATIO-SUUNNITELMA.md`
- Moottoriforkin `AGENT.md` (Kotisatama) — Rust-hookit ja upstream-säännöt

---

## Repot

| Repo | Rooli |
|---|---|
| **Katselin** (tämä) | Android APK, build-skriptit, testiraportit, orkestrointi |
| Kotisatama | Servo-forkki: Rust-hookit, `components/kotisatama/`, JNI |
| adblock-Katselin | Seurannanesto (path-dep moottorista) |
| Katselin-haku | Meilisearch Android-portti |
| Katselin-Consent-O-Matic | Evästeautomaatti (JS-bundle) |
| Katselin.fi | Nettisivut |

## Paikallinen asettelu (oletus)

```
Kotisatama/                 ← sisarushakemisto (sama parent)
├── Katselin/               ← tämä repo
├── Kotisatama/             ← engine (mach)
├── adblock-Katselin/
├── Katselin-haku/
└── Katselin-Consent-O-Matic/
```

Vaihtoehto: `Katselin/engine` git-submoduulina. Polku resolvoituu automaattisesti
(`KATSELIN_ENGINE_ROOT` → `./engine` → `../Kotisatama`).

## Missä koodi elää

| Muutos | Repo |
|---|---|
| Kotlin/Java UI, Gradle, manifest, res | **tämä** (`android/apk/`) |
| Rust embedder-hookit, JNI, whitelist/search-crate | Kotisatama-forkki |
| Filter-list / adblock-crate | adblock-Katselin |
| Meilisearch NDK-binääri | Katselin-haku |

**Parimuutokset (JNI + Kotlin):** tee ensin engine-PR, sitten bumpaa engine-viittaus
ja UI-PR tässä repossa. Älä commitoi ennen kuin paikallinen kokonaisuus on valmis
(ks. työohje: kaikki kerralla lopuksi).

## Android-build

```bash
# WSL2 / Linux, Katselin-juuresta:
./scripts/build-android.sh --skip-bootstrap --target x86_64-linux-android --install --emulator
```

Gradle odottaa `libservoshell.so`-buildia moottorirepossa (`mach build`).

## Kommentit

Uudet kommentit suomeksi; moottoriforkissa säilyy `KOTISATAMA-PATCH: suomi — 中文`.
