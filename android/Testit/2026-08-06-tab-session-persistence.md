# Välilehtien pysyvyys ja muistin hallinta (6.8.2026)

Emulaattoritesti (x86_64): **vaiheet 1–2 OK**. Vaihe 3 jätettiin pois Android-buildista rustc ICE:n vuoksi.

## Repot ja haarat

| Repo | Haara | Sisältö |
|---|---|---|
| **Katselin** | `tab-session-persistence` | Vaihe 1 (TabSessionManager + MainActivity) |
| **Kotisatama** | `tab-session-persistence` | Vaihe 2 (throttling `running_app_state.rs`) |

Emulaattori-APK: `android/Testit/releases/Katselin-tab-session-x64-20260806.apk`

## Smoke-testi (emulaattori, PASS)

1. Avaa 2+ välilehteä eri URL:eilla.
2. Sulje app: `adb shell am force-stop org.servo.servoshell`
3. Avaa uudelleen.

**Havaittu:** Ensimmäinen välilehti aukeaa heti; muut palautuvat hetken päästä (peräkkäinen `newWebView` + `loadUri`). Tämä on odotettu vaihe 1 -käyttäytyminen.

---

## Vaihe 1 — Istunnon tallennus / palautus (OK)

### Tarkoitus

Sovelluksen täysi sulkeminen ei saa unohtaa avoimia välilehtiä.

### Mitä muutettiin

| Tiedosto | Muutos |
|---|---|
| `servoapp/.../TabSessionManager.kt` | **Uusi.** Lukee/kirjoittaa `filesDir/tabs.json` |
| `servoapp/.../MainActivity.kt` | Tallennus `onStop`/`onDestroy`; palautus `onCreate` + `onLoadEnded` |
| `scripts/build-android.sh` | Tuki `CARGO_TARGET_DIR`-overrideen + APK-polun haku |

### Skeema (`tabs.json`)

```json
{
  "version": 1,
  "activeIndex": 0,
  "tabs": [
    {"url": "https://example.com", "title": "Example"}
  ]
}
```

### Käynnistyspolitiikka (vahvistettu)

- Normaali cold start → palauta istunto.
- Widget / `ACTION_VIEW` → **säilytä** istunto ja avaa uusi välilehti (ei korvaa listaa).

### Palautusvirta

```
onCreate
  → loadSession()
  → ensimmäinen URL = ServoView.initialUri (ensimmäinen webview)
  → onLoadEnded (ensimmäinen)
      → completeSessionRestore()
          → newWebView + loadUri jokaiselle lopulle välilehdelle (viiveellä)
          → activateWebView(activeIndex)
          → runDeferredLaunch() (widget/linkki tarvittaessa)
```

### Rajoitukset

- Ei scroll-palautusta, ei back/forward-historiaa per välilehti.
- JS-tila / lomakkeet / kirjautumiset eivät palaudu (kylmä reload URL:sta).

---

## Vaihe 2 — Taustavälilehtien throttling (OK)

### Tarkoitus

Hidasta CPU/timer-kuormaa piilotetuilla välilehdillä (ei vapauta DOM-muistia kokonaan).

### Mitä muutettiin

[`ports/servoshell/running_app_state.rs`](../../Kotisatama/ports/servoshell/running_app_state.rs) — `WebViewCollection::activate_webview`:

```rust
// KOTISATAMA-PATCH: throttlaa taustavälilehdet Android-muistin säästämiseksi — 节流后台标签页以节省Android内存。
#[cfg(feature = "kotisatama")]
webview.set_throttled(id_to_activate != webview_id);
```

- Aktiivinen: `set_throttled(false)`
- Muut: `set_throttled(true)` + olemassa oleva `hide()`/`blur()`

AGENT.md: `#[cfg(feature = "kotisatama")]` + suomi/kiina-kommentti.

### Vaikutus

- Auttaa 5–8 välilehden käytössä.
- **Ei** nosta hard-rajaa (jokainen live-webview on yhä täysi Servo-pipeline).

---

## Vaihe 3 — Discarded-välilehdet (EI mukana buildissa)

### Tarkoitus

Sallia monta välilehteä listassa, mutta vain ~5 täyttä webviewiä muistissa. Loput = metadata (`url`/`title`), materialisoidaan klikkauksella.

### Tutkimustulos (ennen toteutusta)

Servo tukee discardia **ilman moottorimuutoksia**:

| Toimenpide | API |
|---|---|
| Discard | `close_webview` / `WebView` Drop → `CloseWebView` Constellationille |
| Materialize | `WebViewBuilder` + `create_toplevel_webview` uudella `WebViewId`:lla |

Rajoitteet: session history, JS-tila ja scroll menetetään discardissa.

### Mitä yritettiin (sittemmin revertattu)

| Kerros | Muutos |
|---|---|
| `running_app_state.rs` | `TabSlot { url, title, webview_id: Option }`, `MAX_LIVE_WEBVIEWS=5`, `MAX_TAB_ENTRIES=50`, discard/materialize/enforce_tab_limits |
| `window.rs` | `discard_webview_at_tab_index`, `materialize_tab_at_index`, `create_toplevel_webview_for_materialize` |
| `egl/app.rs` | `list_webviews_json` + `"discarded"`, auto-materialize `activateWebView`:ssä |
| `egl/android/mod.rs` | JNI `discardWebView` |
| Katselin Kotlin | `discardWebView()`, TabsDialog “Lepotila” |

### Mikä meni rikki

**Android-käännös (`x86_64-linux-android`, `checked-release`) kaatui rustc ICE:hen:**

```
error: the compiler unexpectedly panicked. This is a bug
note: rustc 1.95.0 … 
query stack during panic:
#0 [check_mod_deathness] checking deathness of variables in module `running_app_state`
```

- Windows `cargo check -p servoshell --features kotisatama` **onnistui** samalla logiikalla.
- ICE tuli vasta cross-compile / `checked-release` -profiilissa.
- Juurisyy epäillään: monimutkainen `#[cfg(feature = "kotisatama")]`-rakenne `WebViewCollection`-implissä (`let-else` + early `return` + erilliset cfg-haarat), joka rikkoo rustc 1.95 deathness-analyysin Android-targetilla.

### Mitä tehtiin sen jälkeen

1. Vaihe 3 -muutokset **revertattiin** Kotisatama-tiedostoista.
2. Vaihe 2 (throttling) **säilytettiin**.
3. Vaihe 1 (Kotlin) **säilytettiin**.
4. Emulaattori-APK rakennettiin vaiheilla 1+2 → smoke PASS.

### Seuraava yritys vaiheelle 3 (suositus)

- Siirrä `TabSlot` + discard-API **omaan moduuliin** (`ports/servoshell/kotisatama_tabs.rs`), ei `running_app_state.rs`-implin sisään.
- Vältä `let-else` + `return` cfg-lohkoissa; käytä selkeitä `if let` -haaroja.
- Pidä `tab_slots`-kenttä aina olemassa (ei cfg struct-kentässä), jos ICE palaa.
- Varmista ensin: `cargo check -p servoshell --target x86_64-linux-android --features kotisatama` ennen täyttä mach-buildia.

---

## Tiedostot nyt (toimiva malli)

### Katselin

- `TabSessionManager.kt` (+ `TabSession.cappedTo(MAX_TABS)` — vanha >5 istunto trimataan)
- `MainActivity.kt` (session restore / save / DeferredLaunch; `MAX_TABS = 5`)
- `strings.xml` (`tabs_discarded` UI-string; `tabs_evicted` LRU-ilmoitus)

### Kotisatama

- `running_app_state.rs` — throttling `activate_webview`:ssä + `MAX_WEBVIEWS = 5` + LRU-eviktio
- `window.rs` — `ids_to_evict` + eviktioilmoitus-flag

### Live-raja (väliaikainen, kunnes vaihe 3)

| Kerros | Raja | Käyttäytyminen |
|---|---|---|
| Rust `MAX_WEBVIEWS` | **5** | 6. webview → sulje LRU |
| Kotlin `MAX_TABS` | **5** | Toast + istunnon restore capped |
| Vaihe 3 discard | ei buildissa | rustc ICE; ks. yllä |

Perustelu: vaihe 2 throttling auttaa, mutta jokainen live-webview on yhä täysi Servo-pipeline. Ilman discardia hard-raja 5 on turvallinen muistiraja.

---

*Päivitetty: 6.8.2026 — emulaattoritesti PASS vaiheille 1–2.*  
*Päivitetty: 7.8.2026 — MAX_LIVE=5 + session `cappedTo` (Wikipedia/profiilit-tehtävä A2).*
