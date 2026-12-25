# Foto ram

Android aplikacija (8.0 i noviji) koja prikazuje slike preko celog ekrana. Slika se nikad ne seče.

## Preuzimanje

**[Preuzmi Foto ram 1.2 (APK)](https://github.com/ivaan-OSA/foto-ram/raw/main/apk/Foto-ram.apk)**

Otvori link na telefonu ili tabletu, pa preuzeti fajl. Ako Android pita, dozvoli instalaciju iz tog pregledača.

## Mogućnosti

- **Redosled:** nasumično, od starijih, od novijih, najmanje puta prikazane
- **Prikaz:** pretapanje (fade) sa zamućenom pozadinom ili polaroid koji pada na crnu podlogu
- **Podaci:** vreme i mesto slikanja iz same slike; naziv mesta daje Android i za to treba internet
- **Slike:** samo sa uređaja; podrazumevano folder kamere, a po želji i drugi folderi koje izabereš
- **Pismo:** latinica ili ćirilica za celu aplikaciju, uključujući datum i mesto; strani nazivi mesta i nazivi foldera ostaju u originalu
- **Trajanje:** 10, 20 ili 30 sekundi
- **Upravljanje:** dodir otvara podešavanja, prevlačenje ulevo/udesno daje sledeću/prethodnu sliku

Aplikacija nema dozvolu za internet. Naziv mesta traži sam Android, na osnovu koordinata iz slike.
Nove slike u izabranim folderima se same dodaju.

## Pravljenje APK-a

Otvori folder u Android Studio ili pokreni `gradle assembleRelease`.
Ključ za potpisivanje (`keystore/app.keystore`) namerno nije u repozitorijumu. Čuvaj ga: bez njega nova
verzija ne može da se instalira preko postojeće. Lozinka ključa se zadaje sa `-Pfotoram.password=...`.

## Fontovi

Caveat (rukopis) i Montserrat, licenca SIL OFL, tekst je u `app/src/main/assets/fonts/`.
