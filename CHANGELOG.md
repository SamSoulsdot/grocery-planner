# Novità

Il formato segue [Keep a Changelog](https://keepachangelog.com/it-IT/1.1.0/) e le versioni [SemVer](https://semver.org/lang/it/).

## [0.2.0] - 2026-12-27

### Aggiunto

- Password dimenticata: un codice ricevuto per email permette di sceglierne una nuova nell'app. Prima l'email arrivava, ma non portava da nessuna parte.
- Pubblicazione gratuita per uso personale: Render per il backend, GitHub Actions per database e prezzi.

### Modificato

- L'app aspetta fino a 75 secondi un server che si sta risvegliando e spiega l'attesa.
- Messaggi chiari quando il servizio non può inviare email.

## [0.1.0] - 2026-12-27

Prima versione.

### Aggiunto

- App Android con Home, Piano, Lista, Supermercati e Profilo, tema chiaro e scuro.
- Motore di pianificazione deterministico con allergie, dieta, tempo ed esclusioni come vincoli rigidi.
- Lista della spesa con confezioni, avanzi, dispensa, prezzi pagati e articoli liberi.
- Catalogo di 95 ricette con fonte, licenza e allergeni verificati in fase di compilazione.
- Archivio di 8.818 punti vendita e 733 prodotti per Esselunga, Lidl, Eurospin, Conad, Coop, ALDI e MD.
- Backend FastAPI con PostgreSQL, RLS, account e sincronizzazione fra telefoni.
- Importazione di listini autorizzati e connettore Open Prices, provato con dati reali.
