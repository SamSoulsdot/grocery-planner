# Sicurezza e dati personali

## Segreti

Nessun segreto è nel repository. L'API facoltativa legge le variabili d'ambiente (`backend/.env.example`), l'app legge da
`android/local.properties` solo valori pubblici. La chiave `service_role` di Supabase non serve e non va mai messa nell'app. La chiave
di firma dell'APK resta fuori dal repository.

## Accesso ai dati

- Ogni richiesta autenticata verifica firma, scadenza, emittente e destinatario del token.
- I permessi sono nel database: la RLS mostra a ogni utente soltanto i propri documenti, qualunque sia la richiesta. Vale anche per
  l'API facoltativa, che esegue le query con il ruolo dell'utente.
- Caricamento dei dati e lettura dei prezzi stanno nello schema `private`, non raggiungibile dalle API. I dati si caricano solo da un commit
  indicato per intero.
- Le tabelle pubbliche sono in sola lettura per gli utenti.

## Sul telefono

- La sessione è cifrata con una chiave AES-256 non esportabile dell'Android Keystore.
- I backup automatici di Android sono disattivati: allergie e sessione non finiscono in copie non richieste.
- Il traffico in chiaro è vietato; la versione debug lo ammette solo verso il computer dello sviluppatore.
- Nessuna posizione, nessun tracciamento, nessuna pubblicità. Permessi: Internet e stato della rete, più quelli che
  WorkManager aggiunge per sincronizzare in background (riattivazione, avvio del telefono, servizio in primo piano).

## Diritti dell'utente

Dal profilo si possono esportare i dati online ed eliminare l'account. L'eliminazione cancella utente e documenti dal database.
Allergie e intolleranze sono dati sulla salute: prima di offrire l'app al pubblico servono un'informativa privacy e una base giuridica
adeguata. È una decisione del titolare del progetto.

## Segnalare un problema

Usare la funzione "Report a vulnerability" del repository GitHub, senza aprire una issue pubblica.
