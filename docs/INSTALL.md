# Installare e compilare l'app

Serve Android 8.0 o successivo.

## Installare l'APK

1. Copiare l'APK sul telefono e aprirlo.
2. Quando Android lo chiede, consentire l'installazione da questa origine.

Oppure, con il debug USB attivo: `adb install app-debug.apk`

La versione debug si chiama `it.groceryplanner.app.debug` e può convivere con quella definitiva.

## Compilare

Requisiti: JDK 17 o successivo, Android SDK con `platforms;android-37.2` e `build-tools;36.0.0`. Android Studio li installa da solo.
Da riga di comando indicare l'SDK con `ANDROID_HOME` oppure con `sdk.dir` in `android/local.properties`.

```bash
cd android
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
```

## Test

```bash
./gradlew :core:test :cloud:test :app:testDebugUnitTest :app:lintDebug
```

I test dell'app girano su Robolectric, senza telefono, e lasciano le schermate in `app/build/screenshots`.

## Versione firmata

La chiave di firma va creata e custodita dal titolare: chi la perde non può più aggiornare l'app pubblicata.

```bash
keytool -genkeypair -v -keystore grocery.jks -alias grocery -keyalg RSA -keysize 4096 -validity 10000
```

Tenere il file fuori dal repository e indicarlo in `android/local.properties`, già escluso da Git:

```properties
grocery.signing.store=/percorso/grocery.jks
grocery.signing.store.password=...
grocery.signing.alias=grocery
grocery.signing.key.password=...
```

In alternativa usare le variabili `GROCERY_SIGNING_STORE`, `GROCERY_SIGNING_STORE_PASSWORD`, `GROCERY_SIGNING_ALIAS` e
`GROCERY_SIGNING_KEY_PASSWORD`. Poi `./gradlew :app:assembleRelease`. Senza chiave l'APK release viene creato ma non è firmato e non si installa.

## Collegare Supabase

Vedi [BACKEND_SETUP.md](BACKEND_SETUP.md). Senza collegamento l'app funziona solo sul telefono.
