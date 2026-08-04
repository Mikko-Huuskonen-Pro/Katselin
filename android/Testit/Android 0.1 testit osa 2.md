# Android-selaimen bugien tutkiminen ja korjaus

Tutki ja korjaa seuraavat kaksi Android-version ongelmaa. Selvitä ensin juurisyy ennen muutosten tekemistä. Korjauksen tulee noudattaa Androidin suositeltuja käytäntöjä eikä rikkoa Servon tai Rust-pohjaisen arkkitehtuurin rakennetta.

---

# 1. Ladattavat tiedostot (PDF, ZIP, DOCX...)

## Nykyinen ongelma

Kun käyttäjä avaa URL-osoitteen, joka palauttaa esimerkiksi:

- application/pdf
- application/octet-stream
- application/zip
- application/msword
- application/vnd.*

selain yrittää renderöidä sisällön HTML:nä.

Tuloksena näkyy esimerkiksi:

```
Unknown content type (application/pdf)
```

## Tutki

Selvitä:

- missä HTTP-vastauksen Content-Type käsitellään
- missä päätetään renderöidäänkö sisältö vai ladataanko se
- huomioidaanko Content-Disposition: attachment -header
- onko Androidissa jo olemassa latausrajapinta
- missä kohdassa JNI:n kautta voidaan käynnistää Androidin DownloadManager

## Korjaa

Toteuta siten, että:

- HTML-renderöintiä yritetään vain renderöitäville MIME-tyypeille
- attachment-header aiheuttaa aina latauksen
- PDF:t, ZIP:t, DOCX:t jne. ladataan Androidin DownloadManagerilla
- käyttäjä saa normaalin Android-latausilmoituksen
- tiedosto tallentuu Downloads-kansioon (tai Androidin oletussijaintiin)
- tuntemattomat MIME-tyypit ladataan, niitä ei yritetä renderöidä

---

# 2. Äänenvoimakkuusnäppäimet eivät toimi

## Nykyinen ongelma

Kun selain on aktiivinen:

- äänenvoimakkuusnäppäimet eivät muuta äänenvoimakkuutta
- Androidin volume-overlay ei ilmesty

Muiden sovellusten kanssa ongelmaa ei esiinny.

## Tutki

Selvitä:

- käsitelläänkö KeyEventit Activityssa
- onko käytössä dispatchKeyEvent()
- onko käytössä onKeyDown()
- palautetaanko volume-näppäimille aina true
- päätyvätkö volume-näppäimet JNI:n kautta Servolle
- estääkö SurfaceView tai GLView tapahtuman etenemisen

## Korjaa

Toteuta siten, että:

- KEYCODE_VOLUME_UP
- KEYCODE_VOLUME_DOWN
- KEYCODE_VOLUME_MUTE

välitetään aina Android-järjestelmälle.

Selain ei saa estää Androidin normaalia äänenvoimakkuuden säätöä eikä järjestelmän volume-overlayn näyttämistä.

---

# Vaatimukset

- Selvitä ensin ongelmien juurisyy.
- Tee mahdollisimman pieni ja selkeä korjaus.
- Säilytä olemassa oleva Rust/Servo-arkkitehtuuri.
- Noudata Androidin virallisia käytäntöjä (DownloadManager, KeyEvent-käsittely).
- Lisää tarvittaessa kommentit, jotka selittävät miksi muutos tehtiin.
- Kerro lopuksi, mitkä tiedostot muuttuivat, mikä oli juurisyy ja miten korjaus testattiin.


## Katselin.fi etusivun tilalle uusi sivu: Kotisatama (Älä tee vielä tätä).

- Kun selaim avautuu, ensimmäisenä näkyviin tulee kotisatama sivu. Siinä neuvotaan miten paikallinen hakukone toimii (Nuoli ylös osoitepalkkiin) Miten seurannanesto pelaa, miten evästeiden automatiikka pelaa. Lokikirjan käyttöön lopuksi ohjeet, katselin ei voi kehittyä ilman aktiivista yhteisöä. Valkoinen teema sivulla, rauhoittava

## Google kun haet, meilisearch tarjoaa vain mapsiä ja kääntäjää. 

Voisiko hakutuloksissa aina olla vaihtoehto "Avomeri" joka ohjaa sinne? Näin kierretään ongelma, että käyttäjä jää jumiin, kun haluaisi googlata jotain, mutta se ei valkoisissa sivuissa enään (Katso kuva Google.png testit kansiosta mille sivulle Avomeri vaihtoehto. Jos sitä klikkaa, tulee varoitus sivu avomerestä ja sitten Qwant-hakusivu, eli normaali avomeri-polku).