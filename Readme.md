# Katselin

Tämä repo yhdistää selainprojektin yhdeksi kokonaisuudeksi.
Moottori on erillisessä Servo-forkissa; Android-rakentaminen ja orkestrointi elävät täällä.

- Moottori: https://github.com/Mikko-Huuskonen-Pro/Kotisatama
- Hakukonemoottori: https://github.com/Mikko-Huuskonen-Pro/Katselin-haku
- Seurannanestot: https://github.com/Mikko-Huuskonen-Pro/adblock-Katselin
- Evästeiden estot: https://github.com/Mikko-Huuskonen-Pro/Katselin-Consent-O-Matic
- Nettisivut/Aloitussivu: https://github.com/Mikko-Huuskonen-Pro/Katselin.fi

## Android

Selaan joka päivä kännykkää, joten teen ensin itselleni täydellisen selaimen, sitten muille.
**Android-rakentaminen on siirretty tähän repoon** (`android/apk`, `scripts/build-android.sh`).

Ohjeet: [android/README.md](android/README.md)  
Repojako: [docs/REPO-JAKO-SUUNNITELMA.md](docs/REPO-JAKO-SUUNNITELMA.md)  
Agenttiohjeet: [AGENT.md](AGENT.md)

```bash
# WSL2, Katselin-juuresta (sisaruscheckout ../Kotisatama vaaditaan):
./scripts/build-android.sh --skip-bootstrap --target x86_64-linux-android --install --emulator
```
