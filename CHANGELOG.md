# Novità

Il formato segue [Keep a Changelog](https://keepachangelog.com/it-IT/1.1.0/) e le versioni [SemVer](https://semver.org/lang/it/).

## [0.4.0] - 2026-12-28

Cambia solo l'aspetto: piano, budget, ricette, dati e account funzionano come nella 0.3.0.

### Modificato

- Nuova identità visiva in tutte le schermate: verde profondo, avorio e dettagli in rame, carattere DM Sans, icone a linea. I nomi dei piatti
  in evidenza usano Cormorant Garamond.
- Home: prima quanto resta del budget, con spesa prevista e budget settimanale, poi il prossimo pasto, lo stato della settimana e che cosa comprare.
- Piano: un riquadro per giorno; ogni pasto si cambia con un tocco.
- Lista: un riquadro per reparto, quantità più leggibili, avanzamento della spesa. I prezzi verificati hanno una spunta, le offerte in corso la scadenza.
- Supermercati: per ogni catena si vedono i prezzi verificati e le offerte in corso sui prodotti della lista.
- Tema scuro ridisegnato. Il tema iniziale è quello chiaro; dal profilo si sceglie chiaro, scuro o come il telefono.
- Icona dell'app.

### Corretto

- Le icone di sistema in alto seguono il tema scelto nell'app, anche quando è diverso da quello del telefono.
- All'avvio non compare più per un attimo il tema sbagliato (da Android 12; prima può restare lo sfondo del tema del telefono).

## [0.3.0] - 2026-12-27

### Aggiunto

- Più supermercati: si scelgono tutti quelli in cui si va, si confrontano e si decide dove comprare ogni prodotto. Dividere la spesa viene
  proposto solo se conviene anche contando il viaggio.
- Cucine preferite, una o più: il piano parte da quelle. Se cambiano a settimana iniziata, l'app chiede se rinnovare anche le ricette in corso.
- Obiettivi: dieta bilanciata, più proteine, più fibre, più vitamine, più ferro, più calcio, meno grassi saturi. Si possono combinare.
- Valori nutrizionali per porzione, stimati dai dati USDA, per le ricette con dosi abbastanza precise.
- 104 ricette nuove, ora 199: 60 vengono da Wikibooks in italiano, le altre da Public Domain Recipes.
- Ricerca unica di piatti, ingredienti e prodotti della lista, che capisce richieste come "pollo veloce senza latte".

### Modificato

- Grafica rifatta: carattere Alegreya Sans, colori e decoro ispirati alle maioliche, schermate più dirette.
- I piani di settimane successive evitano i piatti proposti di recente.
- Se la fonte non dice quanto dura la preparazione, l'app scrive "almeno" e nei filtri aggiunge 15 minuti.

## [0.2.0] - 2026-12-27

### Aggiunto

- Password dimenticata: un codice ricevuto per email permette di sceglierne una nuova nell'app. Prima l'email arrivava, ma non portava da nessuna parte.
- L'app parla direttamente con Supabase: non serve più un server da mantenere.
- Il database aggiorna da solo i prezzi di Open Prices ogni notte.

### Modificato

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
