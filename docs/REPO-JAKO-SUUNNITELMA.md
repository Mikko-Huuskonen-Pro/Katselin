# Katselin päärepo – Android-rakentamisen siirto forkista

**Päivämäärä:** 3.8.2026
**Status:** Käynnissä (V0–V1 paikallinen toteutus aloitettu — ei vielä commitoitu)
**Liittyy:** `android/INTEGRAATIO-SUUNNITELMA.md` (v2), `Katselin-haku/Docs/ANDROID-PORT-SUUNNITELMA.md` (v1.1), Kotisatama-forkin `AGENT.md`

---

## 1. Tausta ja tavoite

Servo-forkin (Kotisatama) upstream-synkronointi muuttuu jatkuvasti vaikeammaksi. Strategia: forkissa säilyy vain se, mikä **on pakko** olla moottorin kanssa samassa puussa (Rust embedder-hookit), ja kaikki irrotettava siirretään omien repojen alle. Tämä Katselin-repo on kokonaisuuden päärepo, joka ohjaa versioita ja kokoaa Android-rakentamisen.

**Arvioitava muutos:** `support/android/apk/`-Gradle-projekti (servoapp + servoview-kulutus) siirtyy Kotisatama-forkista tähän Katselin-repoon.

**Päätösehdotus: muutos on mahdollinen ja kannattaa tehdä nyt**, ennen `android-integraatio`-haaran vaiheen 1 Kotlin-töitä (estolaskuri-UI, valikko, consent-asetukset) – muuten samoja UI-tiedostoja joudutaan muokkaamaan kahdessa paikassa.

---

## 2. Miksi siirto on teknisesti mahdollinen (nyt)

Avainhavainto: **APK-projekti on jo nyt riippumaton Servo-lähdepuusta.** `support/android/apk/settings.gradle.kts` kuluttaa servoview'tä kahdella tavalla:

- `:servoview` – julkaistu Maven-artefakti
- `:servoview-local` – paikallinen projekti (`user.properties`-avaimella `servoViewLocal`), jonka `./mach build` tuottaa

Gradle-projektia ei siis tarvitse asua forkissa; se tarvitsee vain **servoview-AAR:n** (paikallinen build tai artefakti) ja joukon assetteja (whitelist, documents.json, resource_protocol, meilisearch). Kumpikin voidaan osoittaa uuteen sijaintiin.

Lisäksi:

- Katselin-repo on tyhjä (vain Readme + origin GitHubissa) → ei migraatiokonflikteja, puhdas alku.
- servoapp on jo niin voimakkaasti patchattu (KOTISATAMA-PATCH-kommentit `MainActivity.kt`:ssa, manifestissa, `build.gradle.kts`:ssä), että se on käytännössä "Katselin-app" eikä Servon demo – embedder-kulutusmalli on Servon oma tarkoittama käyttötapa.
- Forkin diff upstreamiin pienenee merkittävästi: koko `support/android/apk/**` (Compose-UI, Gradle, manifest, res) poistuu merge-pinnasta. Upstream-muutokset Servon demoappiin eivät enää aiheuta konflikteja – ne portataan tarvittaessa käsin (harvinaista ja vähäarvoista meille).

## 3. Mitä EI voida siirtää forkista

| Jää forkkiin (pakollinen) | Syy |
|---|---|
| `ports/servoshell/` Rust-hookit (`kotisatama.rs`, `running_app_state.rs`-patchit, `egl/app.rs`-patchit) | Käännetään servoshelliin; upstream-konfliktipinta säilyy mutta on jo minimoitu AGENT.md-mallilla |
| `ports/servoshell/egl/android/kotisatama.rs` (JNI-toteutukset) | JNI-funktiot kääntyvät libservoshell.so:hon – Kotlin puolestaan voi olla missä tahansa |
| `components/kotisatama/*` | Ei upstream-pintaa, mutta kuuluvat moottorin workspaceen |
| `resources/resource_protocol/` | Jaettu desktopin kanssa (`servo:haku` myös desktopilla) |
| `config/whitelist.json`, `config/search-index/documents.json` | Jaettu desktop-dev-virran kanssa; Gradle vain kopioi ne (polku päivitetään) |
| `./mach` + Rust-työkaluketjut | Moottorin buildi |

**Johtosääntö:** fork = moottori + sen hookit. Katselin-repo = sovellus, paketointi, orkestrointi, dokumentaatio.

## 4. Kohderakenne

```
Katselin/                          ← TÄMÄ REPO (päärepo)
├── Readme.md
├── AGENT.md                       ← päärepo-tason ohjeet (uusi)
├── docs/
│   ├── REPO-JAKO-SUUNNITELMA.md   ← tämä
│   └── INTEGRAATIO-SUUNNITELMA.md ← siirtyy forkista vaiheessa 4
├── engine/                        ← git submodule → Kotisatama-forkki (pinnattu kommitti)
├── adblock-Katselin/              ← submodule (path-dep toimii: ks. §5)
├── android/
│   ├── apk/                       ← siirretty support/android/apk (servoapp + servoview-local)
│   ├── README.md                  ← build-ohjeet (päivitetty forkista)
│   └── Testit/                    ← testausraportit (Android 0.1, tuleva 0.2)
└── scripts/
    └── build-android.sh           ← orkestroija: engine build → gradle → adb
```

## 5. Siirron yksityiskohdat ja sudenkuopat

1. **servoview-kytkentä:** `settings.gradle.kts`:n `servoview-local`-polku osoitetaan submoduulen mach-tuotokseen (`engine/...`-sijainti). Varmistetaan siirron yhteydessä tarkka mach-generoitu polku ja päivitetään `user.properties`-malli.
2. **Asset-polut:** `build.gradle.kts`:n `repoRoot` (nyt `parent³` → fork-juuri) päivitetään osoittamaan `engine/`-submoduuliin (`whitelist`, `documents.json`, `resource_protocol`) ja myöhemmin `libmeilisearch.so`-jniLibs-kansioihin.
3. **adblock path-riippuvuus:** forkin `content-blocking/Cargo.toml` viittaa `../../../../adblock-Katselin`. Kun fork on submoduulina `Katselin/engine` ja adblock-forkki submoduulina `Katselin/adblock-Katselin`, suhteellinen polku **ratkeaa edelleen** (4 tasoa ylös = Katselin-juuri). Vaatimus: submodule-checkout tasan näillä nimillä. Vaihtoehto myöhemmin: git-riippuvuus (Cargo.toml-kommentti sallii tämän jo).
4. **Whitelist-sync (suljettu repo):** `build-android.sh` lukee `../Kotisataman-suljetut-osat/...` – orkestroija säilyttää saman suhteellisen oletuksen `Katselin/`-juuresta tai saa polun ympäristömuuttujasta.
5. **`extractNativeLibs`:** manifestissa EI ole nyt eksplisiittistä arvoa → myöhempää `libmeilisearch.so`-paketointia varten lisätään `android:extractNativeLibs="true"` `<application>`-elementtiin (muuten kirjastoja ei purkaa levylle eikä exec onnistu). Tehdään vasta vaiheessa 3 (haku), mutta dokumentoidaan nyt.
6. **Pakkausnimike:** `org.servo.servoshell` säilyy toistaiseksi (JNI elää servoview-pakkauksessa, ei apissa) – uudelleennimeäminen `katselin-app`:ksi on oma pieni työnsä myöhemmin (testi #7 koskee vain `app_name`-merkkijonoa).
7. **local.properties / build-outputit / .idea:** eivät siirry gittiin (konekohtaisia) – vain lähde.
8. **Kaksirepo-virta:** JNI (fork) + Kotlin (Katselin) -parimuutokset (esim. estolaskuri-JNI + laskuri-UI) vaativat kaksi PR:ää; submoduuli-pinnaus varmistaa että Katselin viittaa aina tarkkaan engine-kommittiin. Käytäntö: engine-PR ensin, submodule-bump + UI-PR perään.

## 6. Vaiheistus

| Vaihe | Sisältö | Valmiskriteeri |
|---|---|---|
| **V0** | `support/android/apk` kopioidaan `Katselin/android/apk`:iin (historia säilyy forkissa; uusi alku tänne). `.gitignore` build-outputeille. | ✅ Paikallisesti tehty |
| **V1** | engine + adblock submoduulit; `repoRoot`- ja servoview-polut; manifest/build.gradle säilyy muuten ennallaan | ✅ Polut (`engineRoot`) + sisarusresoluutio; submodule myöhemmin. Gradle buildSrc OK; täysi APK vaatii mach-buildin |
| **V2** | `scripts/build-android.sh` orkestroija tänne (kutsuu `engine/mach` + gradle + adb); GitHub Actions -runko (NDK + Rust-target + gradle) | ✅ Skripti paikallisesti; CI myöhemmin |
| **V3** | Forkin siivous: `support/android/apk` poistetaan forkista, `support/android/README.md` korvataan osoittimella tänne; `fetch-meilisearch.sh` siirtyy/korvautuu NDK-artefaktin latauksella (haku-repo) | ✅ Paikallisesti: junction `Kotisatama/support/android/apk` → `Katselin/android/apk`; backup poistettu; linkitysskriptit + README. Git-poisto indeksistä commit-vaiheessa. |
| **V4** | Dokumentaatio: `INTEGRAATIO-SUUNNITELMA.md` + `Testit/` siirtyvät tänne, polkuviittaukset päivitetään; Katselin-repon AGENT.md kirjoitetaan | ✅ Dokumentit kopioitu; AGENT.md kirjoitettu; polkuviittaukset integraatiosuunnitelmassa päivitettävä |

**Ajoitus:** V0–V1 heti (ennen integraatiohaaran vaihetta 1); V3–V4 kun V1–V2 vakiintuneet. Integraatiohaaran Rust-työt (vaiheet 1–3) jatkuvat forkissa normaalisti – siirto ei blokkaa niitä, koska ne ovat `components/kotisatama/`- ja `ports/servoshell/`-puolta.

## 7. Riskit

| Riski | Hallinta |
|---|---|
| servoview-local-polku murtuu siirrossa | V1:n valmiskriteeri on toimiva build ennen jatkoa |
| JNI+Kotlin-parimuutokset kahden repon välillä | Submodule-pinnaus + järjestyssääntö (engine ensin) |
| Upstreamin servoapp-muutokset eivät enää tule gittiin | Hyväksytty: app on jo meidän tuotettamme; portataan käsin tarvittaessa (KOTISATAMA-PATCH-merkinnät dokumentoivat poikkeamat) |
| Kehittäjän WSL-asettelu muuttuu | `android/README.md` päivitetään vastaamaan uutta rakennetta (SDK/NDK-polut, submodule-init) |
| Suljetun repon polku (whitelist-sync) | Env-muuttuja + oletus `Katselin/`-juuren alla |

## 8. Vaikutukset muihin suunnitelmiin

- `Kotisatama/support/android/INTEGRAATIO-SUUNNITELMA.md` (v2): pysyy voimassa; polkuviittaukset `support/android/apk/**` muuttuvat muotoon `Katselin/android/apk/**` V4:ssä; vaiheen 1 Kotlin-tehtävät kohdistuvat jatkossa tähän repoon.
- `Katselin-haku/Docs/ANDROID-PORT-SUUNNITELMA.md` (v1): päivitetty 3.8.2026 integraatiokontrahdilla (artefaktin muoto ja kulutuspaikka = tämä repo). Suunnitelman PoC-ensimmäisyys ja AGENT.md-yhteensopivuus pysyvät.

---

## 9. Päätös ehdotettuna

**Muutos on mahdollinen tässä kohdassa.** Tekninen irrotus on pieni (servoview-mekanismi valmiina), forkko pienenee ja upstream-hallinta paranee tavoitteen mukaisesti. Suositellaan V0–V1 nyt, ennen integraatiotöiden Kotlin-vaihetta.
