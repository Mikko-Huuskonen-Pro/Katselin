# Katselin Android – Integraatiosuunnitelma

**Päivämäärä:** 1.8.2026  
**Päivitetty:** 12.8.2026 — PLAT-1 `<select>` portattu Avomerista (hame.menoinfo.fi OK laitteella)  
**Versio:** 2.14  
**Haara:** Kotisatama `android-integraatio` (Rust) + Katselin-päärepo (APK/UI) + `Katselin-Consent-O-Matic` `katselin-bundle` + `Katselin.fi`  
**Perustuu:** [Testit/Android 0.1 testit.md](Testit/Android%200.1%20testit.md), [Testit/Android 0.1 testit osa 2.md](Testit/Android%200.1%20testit%20osa%202.md), Kotisatama `AGENT.md`, `../docs/REPO-JAKO-SUUNNITELMA.md`

> **v2.14 (12.8.2026):** **PLAT-1** — `<select>` / alasvetovalikot. Portattu Avomerista (testattu OK: hame.menoinfo.fi, arm64 laite). Shell: `PlatformDialogs.kt`, `JNIServo`/`Servo`/`ServoView` (`submitSelectElement`, `dismissSelectElement`, `onShowSelectElement`), `MainActivity.onShowSelectElement`. Moottori: Kotisatama `embedder_prompts.rs` + JNI (sama fork-kommitti kuin Avomeri-build).

> **v2.13 (6.8.2026):** Välilehtien pysyvyys + throttling. Haara `tab-session-persistence`. Emulaattori-smoke PASS (2+ välilehteä säilyy force-stopin jälkeen). Discarded-välilehdet (vaihe 3) deferred — Android-käännös ICE `check_mod_deathness` / `running_app_state`. Dokumentti: [Testit/2026-08-06-tab-session-persistence.md](Testit/2026-08-06-tab-session-persistence.md). APK: `Testit/releases/Katselin-tab-session-x64-20260806.apk`.

> **v2.12 (6.8.2026):** Kotisatama upstream-merge (`52ee5768ff6`, Servo 0.5.0). Katselin: `servoview` Java→Kotlin upstream-mallilla + Kotisatama-JNI (välilehdet, haku, estotilastot, lataukset). `android-sdk-min` version catalogiin (mach-build). Livetest-dokumentti: [Testit/2026-08-06-upstream-servoview-kotlin.md](Testit/2026-08-06-upstream-servoview-kotlin.md). APK: `Testit/releases/Katselin-0.4.0-arm64-20260806.apk`.

> **v2.11:** Final polish ennen livetestausta.

---

## 1. Tavoite

Android-versio on nyt toimivassa perusversiossa. Tässä haarassa integroidaan kolme forkkia yhdeksi toimivaksi kokonaisuudeksi Androidille ja ratkaistaan Android 0.1 -testausraportin havainnot:

| Forkki | Rooli | Testiraportin linkitys |
|---|---|---|
| `adblock-Katselin` | Seurannanesto (Brave adblock-rust 0.13.2) | #8 Cover Your Tracks (🟡 Active; livetesti avoin) |
| `Katselin-Consent-O-Matic` | Evästeiden automaattinen käsittely (Consent-O-Matic 1.1.5) | #14 Evästeiden hyväksyntä (✅ bundle; banneritesti suositeltava) |
| `Katselin-haku` | Meilisearch Androidille (Meilisearch 1.51.0) | ✅ NDK subprocess (live PASS 3.8.2026) |

Lisäksi mukana testiraportin muut huomiot (nimi, kuvake, Google-kierontie, Satama/Telakka, emojit, välilehdet, hakuwidget, whitelist-lisäykset).

---

## 2. Lähtötilanne – kartoitus 1.8.2026

### 2.1 Mitä jo toimii Androidilla

- Whitelist-navigoinnin valvonta (`components/kotisatama/whitelist`, hook `running_app_state.rs::request_navigation()`) – sama Rust-polku desktopin kanssa.
- Hakusivu `servo:haku` + `seed_search`-varahaku (`components/kotisatama/search`).
- Huijausviestien blokkaus (testi #1, 10/10) ja linkkien blokkaus (#2).
- Asset-paketointi APK:hon (`copyKotisatamaAssets` `build.gradle.kts:143`) + ajonaikainen purku (`KotisatamaAssets.java`).

### 2.2 Seurannanesto – juurisyy löydetty 🔍

Testiraportin #8 (Cover Your Tracks: *Blocking tracking ads? No / Blocking invisible trackers? No*) ei johdu puuttuvasta moottorista vaan **suodatinlistan latautumisesta laitteella**:

- `components/kotisatama/content-blocking/src/filter_store.rs` muodostaa polun käännös**aikaisesta** `env!("CARGO_MANIFEST_DIR")`-makrosta ja lukee listan **tiedostojärjestelmästä ajonaikaisesti**.
- Android-laitteella tuo polku (build-koneen WSL-polkua vastaava merkkijono) ei ole olemassa → `load()` epäonnistuu → `service.rs::from_bundled_filters()` lokittaa varoituksen ja palauttaa `Self::inactive()` (**fail-open**).
- `copyKotisatamaAssets` (`build.gradle.kts:143–173`) kopioi whitelistin, documents.json:n, resource_protocolin ja meilisearch-binäärin – **mutta ei `filters.txt`:tä**. Ympäristömuuttujaa listalle ei ole.

Eli Androidilla estoja ei tehty lainkaan (1.8.2026). Moottori (`adblock`-crate, path-riippuvuus `../../../../adblock-Katselin`) ja sieppauspiste (`running_app_state.rs::load_web_resource()` → `kotisatama::should_block_web_resource()`) ovat alustariippumattomia ja toimivat, kun lista latautuu.

**Varmistettu init-ketju (v2, historiallinen diagnoosi):** palvelu käynnistyi laitteella mutta jäi `Inactive`-tilaan. Diagnoosi: `adb logcat | grep content-blocking` → `"Kotisatama content-blocking: Inactive"`.

**Korjattu vaiheessa 1 (3–4.8.2026):** `filters.txt` bundlattu (`include_str!` / asset-polku), lista kattavampi (mm. Cover Your Tracks -domainit), estolaskuri-UI. Emulaattori: `content-blocking: Active`. Cover Your Tracks Yes/Yes = vaihe 5 livetesti.

**Toinen, erillinen puute (v2, historiallinen): listan kattavuus.** Vanha `assets/filters.txt` oli 78-rivinen "moderate"-lista eikä kattanut Cover Your Tracks -simulaattoreita:

| EFF:n testidomain | Simuloi | Vaatimus |
|---|---|---|
| `trackersimulator.org` | Näkyvä mainosseurain | **Pitää estää** |
| `eviltracker.net` | Näkymätön tracking beacon | **Pitää estää** |
| `do-not-tracker.org` | DNT-politiikan noudattava domain | **Pitää latautua** (ei saa estää) |

**Korjattu vaiheessa 1:** lista laajennettu (mm. nuo domainit + EasyPrivacy-pohja). Livetest Cover Your Tracks Yes/Yes = vaihe 5.

### 2.3 Consent-O-Matic – kytketty (4.8.2026)

- **Bundle:** `Katselin-Consent-O-Matic` haara `katselin-bundle` — `npm run build-katselin` → `dist/consent-katselin.js` (~447 KB IIFE; 204 CMP-sääntöä inline; `chrome.storage` / `chrome.runtime` shimit; CSS injektoidaan).
- **EGL:** `egl/app.rs` kutsuu `kotisatama::register_consent_script` (`KOTISATAMA_CONSENT_MODE` + `KOTISATAMA_CONSENT_SCRIPT`). Mode-preamble: `window.__KATSELIN_CONSENT_MODE__`.
- **APK:** `copyKotisatamaAssets` kopioi bundlen → `kotisatama/consent-o-matic.js`; `KotisatamaAssets.prepare` purkaa + asettaa env; `SettingsActivity` valinta *Evästeiden automaattikäsittely* (`consent_mode`: required/all/off, oletus required; vaatii restartin).
- Offline: ei GitHub-hakua ajonaikaisesti.

### 2.4 Meilisearch – binäärispawn ei toimi Androidilla

Vastaus testiraportin kokonaisarvion kysymykseen ("mitä tarkoitettiin, ettei meilisearch onnistu android-versiossa"):

1. Viralliset Meilisearch-binäärit on dynaamisesti linkitetty **glibc**:hen; Androidin **bionic**-libc ei suorita niitä → spawn epäonnistuu → haku käyttää `seed_search`-varahakua (dokumentoitu `support/android/README.md`).
2. Lisärajoite: Android 10+ (targetSdk 29+) estää SELinux-politiikalla koodin suorittamisen sovelluksen yksityisestä **datahakemistosta** – nykyinen `KotisatamaAssets`-malli (purkaa `files/bin/meilisearch` + `setExecutable`, `KotisatamaAssets.java:67–69`) on siksi epäluotettava. **Mutta** sovelluksen **native library directory** (`ApplicationInfo.nativeLibraryDir`) on exec-sallittu: tunnettu malli on paketoida suoritettava binääri APK:hon nimellä `libmeilisearch.so` (jniLibs + `extractNativeLibs`), jolloin asennusohjelma sijoittaa sen native-lib-hakemistoon ja `exec()` onnistuu. Spawn-arkkitehtuuri on siis pelastettavissa ilman kirjastomallia.
3. **AGENT.md-rajoite (määräävä):** AGENT.md kieltää eksplisiittisesti kirjastotason upotuksen: *"Älä yritä upottaa Meilisearchia kirjastotasolla – `components/kotisatama/search/` on HTTP-client ja prosessinhallinta, ei Meilisearch-core."* Arkkitehtuuri pysyy siis: bundlattu binääri → subprocess → `kotisatama-search` kysyy HTTP:llä `127.0.0.1:7700`. Kirjastomalli (JNI, prosessin sisään) on sallittu vain jos AGENT.md:tä päätetään erikseen muuttaa.
4. **Historiallinen (1.8.):** `Katselin-haku`-forkissa ei ollut Android-build-tukea. **Korjattu vaiheessa 3:** NDK-käännös + `libmeilisearch.so` + spawn; live PASS 3.8.2026.

Cross-käännöksen pääesteet (riippuvuuspuusta): `heed/lmdb-master-sys` (C-käännös, todennäköisesti tarvitsee `lmdb-posix-sem`-featuren bionicille), `onig_sys` (tokenizers), `libmimalloc-sys`, `candle/tokenizers`-ML-pino (koko/muisti), `actix-web`-palvelinmalli (korvattava kirjastorajapinnalla).

### 2.5 Komponenttien valmiustilanne

| Komponentti | Desktop | Android tänään | Pääpuute |
|---|---|---|---|
| Seurannanesto (verkko) | ✅ Toimii | ✅ Active (bundled filters) | Cover Your Tracks livetesti (Yes/Yes) |
| Estolaskuri-UI | ✅ Työkalurivissä | ✅ Alapalkki + dialogi | – |
| Cosmetic-esto | ❌ Ei toteutettu | ❌ | Myöhemmäksi (päätös) |
| Whitelist-valvonta | ✅ | ✅ | – |
| Haku (seed) | ✅ | ✅ | – |
| Haku (Meilisearch) | ✅ localhost:7700 | ✅ NDK `libmeilisearch.so` + spawn (live PASS 3.8.) | M4 dump-CDN valinnainen |
| JS-injektio | ✅ `--userscripts` | ✅ Consent userscript EGL:ssä | – |
| Consent-O-Matic | – | ✅ bundle + env + asetukset; logcat PASS | Manuaalinen banneritesti (yle.fi) |
| Välilehdet (UI + max 20) | ✅ Desktop | ✅ Alapalkki + dialogi + LRU + **istunto** (v2.13) | Istunto + throttling OK emulaattorilla; discarded (vaihe 3) deferred — ks. [Testit/2026-08-06-tab-session-persistence.md](Testit/2026-08-06-tab-session-persistence.md) |
| Hakuwidget | – | ✅ Uusi välilehti + tyhjä omnibox | – |
| Lataukset (PDF/ZIP/…) | – | ✅ DownloadManager-handoff | Livetest laitteella |
| Volume-näppäimet | – | ✅ Passthrough Androidille | Livetest overlay |
| Sovelluskuvake (#10) | – | ✅ Punainen K mustalla | – |
| Katselin.fi (#16) | – | ✅ Valkoinen teema + uusi logo | Julkaisu / DNS |

---

## 3. Haarat ja repot

| Repo | Haara | Tarkoitus |
|---|---|---|
| `Kotisatama/Kotisatama` | **`android-integraatio`** ✅ | Pääintegraatiohaara – Rust/Servo Android-työ |
| `Katselin` | päärepo / paikallinen työ | APK, UI, widget, kuvake, `INTEGRAATIO-SUUNNITELMA.md` |
| `Katselin-Consent-O-Matic` | **`katselin-bundle`** ✅ | Standalone JS-bundlen build-kohde (`npm run build-katselin`) |
| `Katselin-haku` | NDK-työ tehty | NDK-käännös + subprocess `libmeilisearch.so` |
| `Katselin.fi` | `cursor/win11-julkaisu-patchit-812c` | #16 valkoinen teema + logo + etusivut |
| `adblock-Katselin` | ei muutoksia aluksi | Käytetään sellaisenaan path-riippuvuutena |

Huomioita:

- `kotisatama-content-blocking` riippuu forkista **path-riippuvuutena** `../../../../adblock-Katselin` → forkkien checkout-asettelu (`C:\Users\gigli\Kotisatama\*`) on säilytettävä myös WSL-buildissa. Dokumentoi vaatimus build-ohjeisiin; CI:ssä myöhemmin git-riippuvuus.
- Työskentely: ominaisuuskohtaiset alahaarat → `android-integraatio`. Testit 0.2 -kierros ennen mergeä mainiin.

---

## 4. Kokonaisarkkitehtuuri

```mermaid
flowchart TB
    subgraph Kotlin["Kotlin UI (servoapp)"]
        MA[MainActivity.kt<br/>omnibox + alapalkki: ESTO + Välilehdet<br/>⋮ → Lokikirja / Asetukset]
        SA[SettingsActivity.kt<br/>evästevalinnat, kokeelliset]
        KA[KotisatamaAssets.java<br/>asset-extract + env-muuttujat]
        WG[SearchWidgetProvider<br/>uusi tyhjä välilehti]
        DL[KotisatamaUi.enqueueDownload]
    end

    subgraph JNI["JNI-kerros"]
        J[egl/android<br/>search, stats, tabs, OpenExternalResource]
    end

    subgraph ServoShell["ports/servoshell (EGL Android)"]
        EAPP[egl/app.rs<br/>UserContentManager + tabs API]
        RAS[running_app_state.rs<br/>load_web_resource / request_navigation / LRU]
        KOT[kotisatama.rs<br/>should_block / search / themes]
    end

    subgraph Komponentit["components/kotisatama"]
        CB[content-blocking<br/>→ adblock-Katselin]
        WL[whitelist]
        SE[search<br/>seed_search + Meilisearch]
    end

    subgraph Forkit["Forkit"]
        AB[adblock-Katselin<br/>engine + filters.txt]
        CO[Katselin-Consent-O-Matic<br/>bundlattu content.js + rules]
        MS[Katselin-haku<br/>subprocess libmeilisearch.so + HTTP]
        FI[Katselin.fi<br/>site #16]
    end

    MA --> J --> RAS
    WG --> MA
    DL --> MA
    KA --> ServoShell
    RAS --> CB --> AB
    RAS --> WL
    KOT --> SE --> MS
    EAPP --> CO
    SA --> J
```

---

## 5. Toteutus vaiheittain

### Vaihe 0 – Haara ja pikakorjaukset (testit #7, #10, #12, #3 väliaikainen)

**Tila (4.8.2026):** valmis paikallisesti (ei commitia / pushia vielä).

1. **Sovelluksen nimi → Katselin** (#7, 🔴): ✅ `android/apk/.../values/strings.xml` + `values-sv`.
2. **Sovelluskuvake** (#10): ✅ punainen K mustalla taustalla — `mipmap/kotisatama.png` (korvasi `kotisatama.webp`); manifest `@mipmap/kotisatama` ennallaan. Lähde: Docs Logo 1 / jaettu brändi Katselin.fi:n kanssa.
3. **Whitelist-lisäykset** (#12): ✅ suljettu lista + sync `index-data/cache/whitelist.json` (Servo-kirja/Kirja host, kirjapino.fi, finlandiakirja.fi).
4. **Google pois whitelistiltä** (#3): ✅ `google.com` + `gemini.google.com` poistettu (maps/translate pidetty).

### Vaihe 1 – Seurannanesto Androidille (#8, 🔴 kriittinen)

**Tila (3.8.2026):** ydin + UI tehty; `cargo test` 9/9; WSL-build + emulaattori: `content-blocking: Active`.

**Tavoite:** Cover Your Tracks → *Yes/Yes*.

1. **Korjaa listan lataus** ✅: `include_str!` (`BUNDLED_FILTERS`) + `KOTISATAMA_FILTER_LIST_PATH`; env → bundled → inactive.
2. **Listan sisältö** ✅: `||trackersimulator.org^`, `||eviltracker.net^`; DNT-domain ei estetty (yksikkötestit).
3. **Estolaskuri-UI** ✅: `blocked_total`; JNI `kotisatamaBlockedStats`; alapalkki estolaskuri; overflow-valikko + Lokikirja (`Katselin/android/apk/.../MainActivity.kt`).
4. **Varmistus**: `adb logcat` → `"Kotisatama content-blocking: Active"`; Cover Your Tracks -uusinta laitteella (tavoite Yes/Yes + DNT-kohta läpi); vertailu Windows-tulokseen; `cargo test -p kotisatama-content-blocking`.
5. **Myöhempänä (ei tämän vaiheen blokki):** cosmetic-esto (`url_cosmetic_resources` + `UserContentManager.add_stylesheet`).

**Hyväksymiskriteerit (vaihe 1):** logcat näyttää `Active`; Cover Your Tracks: *Blocking tracking ads? Yes*, *Blocking invisible trackers? Yes*; alapalkissa laskuri joka kasvaa estoista; Lokikirja avautuu valikosta; yksikkötestit vihreät.

### Vaihe 2 – Evästeautomaatti Consent-O-Matic (#14, 💡) — **toteutettu 4.8.2026**

**Tavoite:** pakollisten evästeiden automaattinen hyväksyntä, oletuksena päällä.

**Toteutus:**

1. **Forkki (`Katselin-Consent-O-Matic`, haara `katselin-bundle`)** — `npm run build-katselin`:
   - Entry `Extension/katselinEntry.js` + shim `katselinChromeShim.js` + `scripts/merge-rules.js` (204 CMP-avainta).
   - Output: `dist/consent-katselin.js` (ei background/popup/editor; ei remote-fetch).
   - Mode: `window.__KATSELIN_CONSENT_MODE__` = `required`|`all`.
2. **Kotisatama:** `register_consent_script` in `ports/servoshell/kotisatama.rs`; kutsu `egl/app.rs` (`#[cfg(all(feature = "kotisatama", target_os = "android"))]`).
3. **APK:** `copyKotisatamaAssets` + `KotisatamaAssets` env (`KOTISATAMA_CONSENT_*`) + `SettingsActivity` radio (`consent_mode`).
4. **Testit (manuaalinen):** yle.fi / hs.fi banneri; sivu ilman sääntöä; `off` + restart → ei injektiota. Logcat: `Kotisatama consent: script registered`.

**Hyväksymiskriteerit (vaihe 2):** ✅ koodi + asset-putki + WSL-build + emulaattori: logcat `Kotisatama consent: script registered (mode=required, …/consent-o-matic.js)` (4.8.2026). Manuaalinen banneritesti (yle.fi) suositeltava.

### Vaihe 3 – Meilisearch Androidille (`Katselin-haku`, kokonaisarvion vaatimus)
https://github.com/Mikko-Huuskonen-Pro/Katselin-haku/Docs
/ANDROID-PORT-SUUNNITELMA.md

**Strateginen valinta (AGENT.md-yhteensopiva, lukittu):** arkkitehtuuri säilyy **subprocess + HTTP** kuten AGENT.md määrää (`kotisatama-search` = HTTP-client + prosessinhallinta, `127.0.0.1:7700`). Kirjastotason upotusta (JNI, prosessin sisään) **ei tehdä** – AGENT.md kieltää sen eksplisiittisesti. Exec-rajoitus kiertyy paketoimalla NDK-binääri **native library directoryyn** (`libmeilisearch.so`-malli), ei app-private-hakemistoon.

**Validoitu PoC-todistus (3.8.2026):** PoC 1–4a + M1–M3 + **live PASS**. App spawnaa `libmeilisearch.so` nativeLibraryDiristä; `/health` available; indeksi `documents` 2382 dokuments (seed).

Vaiheistus forkissa — **valmis ydin:**

- ~~**PoC 3**~~ ✅ actix-web + tokio
- ~~**PoC 4a**~~ ✅ heed/LMDB (POSIX mutex; ei posix-sem)
- ~~**M1 – NDK-käännös**~~ ✅ `Katselin-haku/android/build-android.sh`
- ~~**M2 – APK-paketointi**~~ ✅ jniLibs `libmeilisearch.so`
- ~~**M3 – Polun osoitus**~~ ✅ Assets + spawn cwd/db/dump/snapshot
- **M4 – dump-CDN (valinnainen):** seed toimii jo; crawler→dump→`--import-dump` myöhemmin jos indeksi pitää päivittyä ilman APK-rebuildia
- **Vara:** `seed_search` fallbackina

**Riskit:** APK-koko (~40–50 MB binääri). Tekniset riskit (LMDB/actix/exec/cwd) rauhoitettu.

**Hyväksymiskriteerit (vaihe 3):** ✅ PoC + M1–M3 + emulaattori spawn/health/indeksi. M4 dump-CDN ei blokkaa.

### Vaihe 4 – Satama ja käyttökokemus (#3, #4, #6, #11, #13, #15) — **A + UI-viimeistely 4.8.2026**

**Toteutettu (vaihtoehto A):**

1. **#6 Omat Satama-lisäykset hakuun** ✅ — `append_whitelist_documents` + `user_entries()`; `reload_search_index` add/remove jälkeen; unit-testit ok.
2. **#4 Emoji → SVG** ✅ — `haku-icons.js` inline-SVG (`currentColor`); `auth` lisätty; `typeDot` CSS; emulaattori OK.
3. **#13 Max 20 välilehteä** ✅ — `WebViewCollection.access_order` + LRU-evict `add_webview`:ssä; aktiivista ei suljeta.
4. **#11 Hakuwidget** ✅ — `SearchWidgetProvider` + `EXTRA_FOCUS_SEARCH` / `EXTRA_OPEN_BLANK`.

**Android-välilehti-UI (4.8.2026, tarve #13-testaukseen):**

- Alapalkista poistettu Asetukset + Historia (ovat ⋮-valikossa); tilalle **Välilehdet** (lukumäärä + dialogi: lista, uusi, sulje, vaihto).
- Leveällä näytöllä välilehtinappi yläpalkissa.
- JNI: `listWebViews` / `newWebView` / `activateWebView` / `closeWebView` (`egl/android/mod.rs` + `Servo`/`ServoView`/`JNIServo`).
- Rust: `list_webviews_json`, `new_webview_blank`, `activate_webview_index`, `close_webview_index` (`egl/app.rs`).

**Widget-korjaukset (käyttäjäpalaute 4.8.2026):**

1. Widget → aina **uusi tyhjä välilehti**, kun sovellus on jo auki (`onNewIntent` → `newWebView`); kylmäkäynnistys: `about:blank` ensimmäiselle välilehdelle (`initialUri`).
2. Omnibox ei näytä `about:blank`-tekstiä tyhjällä sivulla (`omniboxDisplayUrl`); fokus + `selectAll` widgetistä.

**Muisti / emulaattori:** jokainen välilehti on täysi Servo-webview; piilotetut eivät vapauta muistia. Emulaattorilla ~5 välilehteä riittää hidastamaan. **v2.13:** taustavälilehtien `set_throttled(true)` käytössä; istunto palautuu force-stopin jälkeen. Discarded-välilehdet (max live vs. metadata) deferred — rustc ICE Android-käännöksessä (ks. [Testit/2026-08-06-tab-session-persistence.md](Testit/2026-08-06-tab-session-persistence.md)).

**Jätetty pois (päätökset / rajaus):** Avomeri→Qwant UX-muutos; Google-redirect-purku; Telakka-jatkosuunnitelma; #15 whitelist-prosessi (jatkuva).

**Hyväksymiskriteerit (vaihe 4):** koodi valmis; manuaalinen emulaattorivarmistus: haku + ikonit + widget (uusi välilehti + tyhjä omnibox) + välilehti-dialogi OK.

### Vaihe 4B – Android 0.1 testit osa 2 + #16 — **toteutettu 4.8.2026**

Lähde: [Testit/Android 0.1 testit osa 2.md](Testit/Android%200.1%20testit%20osa%202.md).

1. **Ladattavat tiedostot (PDF, ZIP, DOCX…)** ✅  
   - Juurisyy: Servo yritti renderöidä ei-HTML MIME:t HTML:nä (`handle_page_headers_available`).  
   - Korjaus: `Content-Disposition: attachment` tai `application/*` (ei xhtml/xml) → `AbortLoadUrl` + `EmbedderMsg::OpenExternalResource` → JNI `onOpenExternalResource` → Android `DownloadManager` (`KotisatamaUi.enqueueDownload`).  
   - Upstream-patchit merkitty `KOTISATAMA-PATCH` + Revisit (`script_thread.rs`, `embedder`, `servo`, `webview_delegate`).  
   - Livetest laitteella vielä avoin.

2. **Äänenvoimakkuusnäppäimet** ✅  
   - Juurisyy: `ServoView.onKeyDown/Up` nielaisi kaikki näppäimet paitsi Back.  
   - Korjaus: `KEYCODE_VOLUME_UP/DOWN/MUTE` palauttavat `false` → järjestelmän volume-overlay.  
   - Emulaattori: `dumpsys audio` näytti `adjustSuggestedStreamVolume`; overlay livetestissä.

3. **#16 Katselin.fi** ✅ (repo `Katselin.fi`, haara `cursor/win11-julkaisu-patchit-812c`)  
   - Valkoinen / light-teema (`style.css` CSS-muuttujat; `color-scheme: light` HTML:issä).  
   - Uusi jaettu logo: punainen K mustalla (`assets/logo.png`; brand-mark / favicon / hero).  
   - FI/SV-etusivut: paikallinen haku, seurannanesto, evästeautomaatti, lokikirja/palaute, sideload/lataus-CTA.

**Huom (osa 2.md, ei tässä kierroksessa):** “Kotisatama-aloitussivu” ja “Avomeri-vaihtoehto hakutuloksissa” — merkitty myöhemmäksi; älä sekoita final polish -scopeen.

### Vaihe 5 – Varmistus ja julkaisuvalmius

1. **Testit 0.2**: kaikki 16 kohtaa uudelleen + uudet osat (estolaskuri, consent, Meilisearch, välilehdet, widget, lataukset, volume).
2. **Cover Your Tracks** laitteella ja emulatorilla – tavoite Yes/Yes.
3. Emulaattori **x86_64** + fyysinen laite **arm64** (kaksi APK-varianttia, ks. README).
4. Sideload-paketti + asennusohje; Katselin.fi-latauslinkit / DNS kun sisältö valmis.
5. **AGENT.md:n PR-checklist ennen mergeä mainiin:**
   - `cargo build` toimii ilman `--features kotisatama` (upstream ei rikkoudu)
   - `cargo build --features kotisatama` toimii
   - Ei muutoksia `components/[upstream]/`-tiedostoissa ilman `KOTISATAMA-PATCH`-kommenttia
   - Whitelist-/haku-/estologiikka `components/kotisatama/`-crateissa, hookit `ports/servoshell/`:ssä
   - `./mach build --release` toimii (desktop)
   - Uudet tiedostot sallituissa paikoissa (`components/kotisatama/`, `ports/servoshell/`, `Katselin/android/apk/`)
6. **Commitit / push** across Kotisatama, Katselin, Katselin.fi, Consent-O-Matic (käyttäjän pyynnöstä).

**Hyväksymiskriteerit (vaihe 5):** Testit 0.2 -raportti täytetty; Cover Your Tracks Yes/Yes molemmilla APK-varianteilla; `build-android.sh` ajaa yksikkötestit vihreänä; APK asentuu puhtaalle laitteelle; lataus + volume OK laitteella; välilehtien muistikäyttäytyminen dokumentoitu.

---

## 6. Testihavainnot → toimenpiteet

| # | Testi / havainto | Tila | Toimenpide | Vaihe |
|---|---|---|---|---|
| 1 | Huijausviestin blokkaus | ✅ | Regressiona testattava 0.2-kierroksella | 5 |
| 2 | Linkkien blokkaus | ✅ | Regressiona | 5 |
| 3 | Google kiertää Sataman | 🟡 | Google pois whitelistiltä ✅; redirect-purku myöhemmin | 0 + myöhem. |
| 4 | Emojit hakutuloksissa | ✅ | SVG-ikonit `haku-icons.js` (4.8.2026) | 4 |
| 5 | Oikotie.fi | ✅ | Ei toimenpiteitä | – |
| 6 | Satama / Telakka + portti → Qwant | 🟡 | Omat kohteet hakuun ✅; Telakka myöhemmin; Avomeri UX ei muuteta | 4 |
| 7 | Sovelluksen nimi | ✅ | `app_name` → Katselin (fi+sv) | 0 |
| 8 | Cover Your Tracks | 🟡 | Active + lista + estolaskuri ✅; livetesti Yes/Yes avoin | 1 + 5 |
| 9 | Yle Areena | ✅ | Ei korjata (raportin mukaan) | – |
| 10 | Sovelluskuvake | ✅ | Punainen K mustalla (`mipmap/kotisatama.png`, 4.8.2026) | 0 |
| 11 | Hakuwidget | ✅ | Uusi välilehti + tyhjä omnibox (4.8.2026) | 4 |
| 12 | Whitelist-lisäykset | ✅ | 4 kohdetta whitelistiin | 0 |
| 13 | Välilehdet max 20 | ✅ | LRU + Android-välilehti-UI (4.8.2026); max/throttling livetestin jälkeen | 4 |
| 14 | Evästeiden hyväksyntä | ✅ | Consent-O-Matic bundle + EGL + asetus; banneritesti suositeltava | 2 |
| 15 | Whitelist jatkuvuus | 💡 | Prosessi | myöhem. |
| 16 | Katselin.fi | ✅ | Valkoinen teema + uusi logo + etusivut FI/SV (4.8.2026) | 4B |
| – | Meilisearch Androidille | ✅ | subprocess + `libmeilisearch.so`; live PASS 3.8.2026; M4 dump valinnainen | 3 |
| – | Lataukset (PDF/ZIP/…) | ✅ | DownloadManager-handoff (koodi); livetesti avoin | 4B |
| – | Volume-näppäimet | ✅ | Passthrough; livetesti overlay | 4B |

---

## 7. Riskit ja niiden hallinta

| Riski | Vaikutus | Hallinta |
|---|---|---|
| LMDB/heed ei käännödy NDK:lla | Meilisearch-subprocess viivästyy | M1 ensimmäisenä; fallback = rikastettu `seed_search` |
| Consent-bundlen chrome-shimit puutteelliset | Evästebannerit jäävät osin käsittelemättä | Vaihe 2 testijoukko; sääntöpäivitykset upstreamista säännöllisesti |
| Suljetut shadow root -DOM:t | Osa CMP:istä tavoittamatta | Hyväksytään aluksi (chrome.dom ei saatavilla Servossa) |
| Suodatinlistan koko / muistinkäyttö laitteella | Hitaus | Serialisoitu engine; profilointi arm64-laitteella |
| `path`-riippuvuus `adblock-Katselin` | Build hajoaa jos asettelu muuttuu | Dokumentoitu; CI:ssä git-pinni |
| Kaksi APK-varianttia (x86_64/arm64) | Testaustyö tupla | Testit 0.2 -checklist molemmille |
| Useita välilehtiä (Servo webview per tab) | Emulaattori / heikko laite kaatuu | Livetest arm64; mahdollinen max 5–8 + `set_throttled` myöhemmin |
| Download-patch `components/script/` | Upstream-merge-konflikti | `KOTISATAMA-PATCH` + Revisit kun Servolla download-API |

## 8. Avoimet päätökset (tarvitaan ennen vaiheiden loppuunviemistä)

1. **Satama-portin UX** (#6): säilyykö Avomeri→Qwant-käytös sellaisenaan vai muutetaanko? (Suositus: selkeämpi "Poistut Satamasta" -välisivu, toiminnallisuus säilyy.) Päätös: Ei tehdä muutoksia toimintaan
2. ~~Meilisearch-toteustapa~~ → **ratkaistu AGENT.md:llä:** subprocess + HTTP säilyy; binääri paketoidaan native-lib-hakemistoon (`libmeilisearch.so`). Kirjastomalli sallittu vain jos AGENT.md:tä päätetään erikseen muuttaa.
Päätös: Jos meilisearch saadaan toimimaan subprocess-mallilla, etenemme sillä
3. **Consent-sääntöjen lähde**: build-aikainen bundle (suositus, offline) vs. ajonaikainen haku upstreamista + cache.
Päätös: Build-aikainen bundle
4. **Cosmetic-esto** otetaanko julkaisuun vai myöhempään (verkko-esto riittää Cover Your Tracks -tavoitteeseen).
Päätös: Myöhemmin
5. **Hakukokemus ilman Googlea** (#3): riittääkö whitelist-poisto vai tarvitaanko Satama-hakuun parannuksia ensin?
Päätös: Whitelist poisto riittää
---

## 9. AGENT.md-yhteensopivuus ja upstream-strategia

Tämän haaran muutokset on arvioitu `AGENT.md`:n sääntöjä vasten (1.8.2026). **Johtopäätös: suunnitelma on yhteensopiva yhden korjatun poikkeaman jälkeen** – vaihe 3:n alkuperäinen kirjastomalli (JNI, prosessin sisään) rikkoi AGENT.md:n eksplisiittistä kieltoa ja on korvattu subprocess-mallilla (v2).

### Noudatettavat säännöt kaikissa tämän haaran muutoksissa

| AGENT.md-sääntö | Miten suunnitelma noudattaa |
|---|---|
| Oma koodi `components/kotisatama/`-crateissa | Estolistan lataus-, palvelu- ja tilastomuutokset `content-blocking`-cratessa; Satama-haun laajennus `search`-cratessa; consent-skriptin latauslogiikka servoshellin `kotisatama.rs`:ssä |
| Embedder-hook ensisijainen – ei `components/net/`, `components/script/`, `components/layout/` | Esto embedder-hookeissa (`load_web_resource`, `request_navigation`); consent käyttää userscripts-mekanismia; välilehtikapin hook servoshellissä. **Poikkeus (4.8.):** lataustunnistus `script_thread.rs::handle_page_headers_available` — response-headereita ei näe pelkästään embedderissä; merkitty `KOTISATAMA-PATCH` + Revisit |
| Upstream-tiedostoihin vain minimaaliset, merkityt patchit | `egl/app.rs`, `running_app_state.rs`, `script_thread.rs` (download), `embedder`/`servo`/`webview_delegate` (`OpenExternalResource`), `MainActivity.kt`/`SettingsActivity.kt`/`strings.xml` — kaikki `KOTISATAMA-PATCH`-kommentein (suomi — 中文) |
| Kommenttimuoto: suomi — 中文 | Pakote kaikille uusille/muokatuille kommenteille; vanhat kommentit päivitetään samaan muotoon tiedostoa muokatessa |
| Feature flag (`kotisatama`) upstream-hookuissa | Consent-rekisteröinti `#[cfg(all(feature = "kotisatama", target_os = "android"))]`-blokissa (mallia `egl/app.rs:313/332`) |
| `Cargo.lock`: synkronoituu mergessä | Ei uusia workspace-crateja Kotisatama-repoon tässä suunnitelmassa (consent = JS-asset, meilisearch = erillinen fork-repo) |
| Meilisearch: subprocess + HTTP, ei kirjastoupotusta | Vaihe 3 v2: binääri native-lib-hakemistosta, `kotisatama-search` koskematon |
| Android = servoshell EGL, ei Tauri | Koko suunnitelma EGL-polulla |
| Whitelist-skeema 2.1 | Lisäykset/muutokset whitelist-lähdeputken kautta, skeeman mukaisesti |

**Ennen jokaista upstream-johdannaisen tiedoston muokkausta:** tarkista `docs/Puhdistukset (1).md` -rekisteri – tiedosto saattaa olla jo käsitelty tarkoituksellisesti. Aiempi hyväksytty suunnitelma samasta aiheesta: `docs/ADBLOCK-RUST-INTEGRAATIOSUUNNITELMA.md` (lukitut päätökset 27.7.2026: Kotisatama-malli, feature-flag, minimaaliset patchit) ja `docs/ADBLOCK-VERKKOPOLKU-AUDIT.md` (kytkentäpiste). Tämä suunnitelma on niiden jatkono Android-osalta, ei korvaa niitä.

### Upstream-synkronointi tässä haarassa (pitkäikäinen integraatiohaara)

Servo kehittyy aktiivisesti → haara pidetään ajan tasalla AGENT.md:n prosessilla:

1. `git fetch upstream && git log HEAD..upstream/main --oneline` (katsotaan mitä tulee)
2. `git merge upstream/main` **agentivetoisesti, ei manuaalisesti** (AGENT.md: "Upstream-synkronointi tehdään Agentilla")
3. Konfliktit osuvat tyypillisesti `ports/servoshell/`-patch-kohtiin (`KOTISATAMA-PATCH`-merkit) → ratkaisu: **ota upstream-muutos, lisää oma patch perään** – älä hylkää upstream-muutosta
4. Varmistus jokaisen synkin jälkeen: `cargo build` JA `cargo build --features kotisatama` + `build-android.sh`
5. Synkataajuus: vähintään ennen jokaisen vaiheen alkua ja ennen Testit 0.2 -kierrosta

Tiedostoluokat ja riskit: haaran suurimmat upstream-tiedostopatchit ovat `egl/app.rs`:ssä (suhteellisen stabiili) ja `MainActivity.kt`:ssä (Compose-UI, voi muuttua upstreamissa – patchit pieninä ja hyvin merkittyinä). `components/kotisatama/`-muutokset eivät koskaan konfliktoi.

---

## Liite A – Avaintiedostot

| Asia | Polku |
|---|---|
| Estolistan lataus (korjattava) | `components/kotisatama/content-blocking/src/filter_store.rs` |
| Fail-open-palvelu | `components/kotisatama/content-blocking/src/service.rs` |
| Estotilasto (laajennettava: total) | `components/kotisatama/content-blocking/src/statistics.rs` |
| Init-ketju (varmistettu) | `ports/servoshell/running_app_state.rs:255` → `ports/servoshell/kotisatama.rs:110–112` |
| Sieppauspiste | `ports/servoshell/running_app_state.rs` (`load_web_resource`) |
| Estopäätös + wrapperit UI:lle | `ports/servoshell/kotisatama.rs` (`should_block_web_resource`:145, `blocked_count_on_page`:190, `content_blocking_active`:195) |
| Välilehtirekisteri (20-kapin hook) | `ports/servoshell/running_app_state.rs` (`MAX_WEBVIEWS`, `access_order`, `ids_to_evict`) |
| Välilehti-JNI + UI | `egl/android/mod.rs` (`listWebViews`…); `egl/app.rs`; `MainActivity.kt`; `servoview` `Servo.kt`/`ServoView.kt`/`JNIServo.kt` |
| Hakuwidget | `SearchWidgetProvider.kt`, `res/layout/search_widget.xml`, `res/xml/search_widget_info.xml` |
| Lataus-handoff (upstream + Android) | `components/script/script_thread.rs` (`OpenExternalResource`); `embedder`/`servo`/`webview_delegate`; `egl/android/mod.rs` (`onOpenExternalResource`); `KotisatamaUi.enqueueDownload` |
| Volume-näppäimet | `servoview/.../ServoView.kt` (`KEYCODE_VOLUME_*` → passthrough) |
| Sovelluskuvake (#10) | `android/apk/servoapp/src/main/res/mipmap/kotisatama.png` |
| Katselin.fi (#16) | `../Katselin.fi/style.css`, `index.html`, `fi/index.html`, `sv/index.html`, `assets/logo.png` |
| Userskripti-mekanismi | `components/servo/user_content_manager.rs`, tyyppi `components/shared/embedder/user_contents.rs:103`, kytkentämalli `ports/servoshell/desktop/app.rs:115–124` |
| EGL-init (consent-kytkentä tänne) | `ports/servoshell/egl/app.rs` (UserContentManager + `register_consent_script`) |
| Android JNI (search/report/stats/tabs/download) | `ports/servoshell/egl/android/mod.rs` + `egl/android/kotisatama.rs` |
| Asset-paketointi | `Katselin/android/apk/servoapp/build.gradle.kts` (`copyKotisatamaAssets`) |
| Asset-purku + env (huom: ei korvaa olemassa olevaa) | `Katselin/android/apk/.../KotisatamaAssets.java` |
| UI (alapalkki; estolaskuri + välilehdet + overflow) | `Katselin/android/apk/.../MainActivity.kt`, `KotisatamaUi.java` |
| Asetukset (SharedPreferences-malli) | `Katselin/android/apk/.../SettingsActivity.kt` |
| Haku + varahaku (Satama-laajennus) | `components/kotisatama/search/src/lib.rs` (`SearchClient`, `seed_search`, `user_entries`) |
| Käyttäjän whitelist-overlay | `components/kotisatama/whitelist/src/user.rs` (`domain_hosts`, `user_whitelist_path`) |
| Emoji-kuvakkeet (#4) | `resources/resource_protocol/haku-icons.js` (inline SVG) |
| Meilisearch-fetch / NDK | `Katselin/android/` / `scripts/fetch-meilisearch.sh` + jniLibs |
| Build-putki | `scripts/build-android.sh` |
| Consent-moottori | `Katselin-Consent-O-Matic/Extension/ConsentEngine.js`, `GDPRConfig.js` |
| Meilisearch-forkki | `Katselin-haku` (`crates/milli`, `heed`-riippuvuus `crates/milli/Cargo.toml`) |
| Kehitysohjeet (määräävä) | `AGENT.md` |
| Siivousmuutosten rekisteri (tarkista ennen patchausta) | `docs/Puhdistukset (1).md` |
| Aiempi adblock-suunnitelma + kytkentäaudit | `docs/ADBLOCK-RUST-INTEGRAATIOSUUNNITELMA.md`, `docs/ADBLOCK-VERKKOPOLKU-AUDIT.md` |
