# Stato del progetto

Aggiornato il 28 dicembre 2026. Versione 0.4.0.

## In sintesi

L'app e il motore funzionano senza server. Account, sincronizzazione e prezzi passano da un progetto Supabase, attivo dal 27 dicembre 2026 e
provato dal vero: l'app gli parla direttamente. **I prezzi reali sono pochissimi**:
le catene non offrono un accesso autorizzato e l'archivio aperto Open Prices copre poco l'Italia. I costi sono quindi quasi tutti stime,
dichiarate come tali, e il confronto fra supermercati resta spesso "dati insufficienti".

La 0.4.0 ridisegna tutte le schermate, con tema chiaro e scuro, senza toccare motore, dati e servizi.

La 0.3.0 ha portato la scelta di più supermercati e cucine, gli obiettivi nutrizionali e un ricettario raddoppiato. Quattro
settimane di fila da 14 pasti, con budget ampio, danno 56 piatti diversi.

## Cicli

| Ciclo | Stato | Che cosa resta |
|---|---|---|
| 0. Fattibilità | Completato | |
| 1. App Android | Completato | |
| 2. Backend e database | Completato | L'app usa Supabase; l'API Python resta facoltativa |
| 3. Ricette | Completato | 199 ricette, 171 con valori nutrizionali stimati. Una revisione umana degli allergeni è consigliata prima di distribuire l'app |
| 4. Pianificazione | Completato | |
| 5. Lista della spesa | Completato | |
| 6. Supermercati | **Parziale per limiti esterni** | I sette connettori funzionano. Prezzi scarsi, offerte assenti (vedi sotto) |
| 7. Integrazione | Completato | |
| 8. Qualità e rilascio | Completato per l'APK di prova | Chiave di firma del titolare, prova su telefoni fisici |

## Test

Ultima esecuzione completa: 28 dicembre 2026 per l'app, 27 dicembre per catalogo e database, che non sono cambiati.

| Suite | Superati | Falliti |
|---|---|---|
| Motore Android (`:core`) | 96 | 0 |
| Client e sincronizzazione (`:cloud`) | 28 | 0 |
| App su Robolectric: dati, account, sincronizzazione (MockK), percorsi completi, contrasti e temi (`:app`) | 44 | 0 |
| Catalogo, valori nutrizionali, database e API Python con PostgreSQL reale | 303 | 0 |
| End-to-end: client dell'app, PostgREST e PostgreSQL reali, accesso simulato (GitHub Actions) | 4 | 0 |
| Le stesse prove sul progetto Supabase reale, con account usa e getta poi eliminati | 4 | 0 |

Altri controlli: Android Lint e ruff senza segnalazioni, `pip-audit` senza vulnerabilità note, nessun segreto trovato nel repository.

### Aspetto

- Ogni schermata viene aperta e fotografata con il tema chiaro, con quello scuro e su un telefono da 320 dp con caratteri ingranditi.
- Contrasti misurati nei due temi: almeno 4,5 a 1 per i testi, 3 a 1 per icone, contorni e barre.
- Il costo del singolo pasto non è mostrato: il motore calcola il costo della settimana intera, perché le confezioni servono a più piatti.
  Quando si cambia un pasto si vede di quanto varia la spesa.

### Prova su emulatore (Android 14)

- **APK release** (firmato con una chiave usa e getta): configurazione iniziale, piano, lista, funzionamento senza rete, supermercati,
  sostituzione di un pasto con ricalcolo di costo e budget, avviso di budget superato con alternative.
- **Aggiornamento** da una versione precedente: piano e dati conservati.
- **Aggiornamento dalla 0.3.0 alla 0.4.0** (APK debug): piano, spesa e budget conservati. Il tema scelto resta dopo il riavvio, vale anche se il
  telefono usa l'altro, e "Come il telefono" cambia insieme al telefono.
- **APK debug**: configurazione iniziale, piano e lista.
- Nessun crash dell'app. L'emulatore non aveva accelerazione hardware, quindi i suoi tempi non dicono nulla su un telefono vero.

### Prestazioni

| Misura (computer di sviluppo) | Risultato |
|---|---|
| Primo piano dopo l'avvio | circa 105 ms (340 prima dell'ottimizzazione) |
| Piano, mediana e massimo su 144 profili diversi | 13 ms e 170 ms |
| API: catalogo completo | 21 ms, 283 kB |
| API: negozi, prodotti, prezzi, ricette | 4-7 ms |

L'immagine Docker del backend viene costruita e avviata a ogni modifica da GitHub Actions.

### Prova sul progetto Supabase

- Accesso, sincronizzazione fra due telefoni, unione di modifiche contemporanee, esportazione, cambio password con codice, eliminazione dell'account.
- Un account non legge, non modifica e non cancella i dati di un altro, nemmeno con richieste scritte a mano; le funzioni interne non sono raggiungibili.
- Dall'app sull'emulatore, attraverso un ponte locale verso il progetto: aggiornamento dalla versione 0.1.0 con piano conservato, accesso,
  primo invio dei dati, riavvio con sessione conservata, prezzi scaricati, account eliminato.
- Lettura notturna dei prezzi eseguita dal database: 165 prezzi in 5 secondi, gli stessi per catena della versione Python.

Non provati: telefoni fisici, le email di Supabase (conferma dell'indirizzo e codice per la password).

## Integrazioni

| Integrazione | Stato |
|---|---|
| Ricette public-domain-recipes e Wikibooks in italiano | Attive, incluse nell'app |
| Valori nutrizionali USDA | Attivi, stime su ingredienti crudi. Per alcuni prodotti italiani vale un alimento simile |
| Punti vendita Overture Maps | Attiva, 8.818 negozi delle sette catene |
| Prodotti Open Food Facts | Parziale: 733 prodotti, associazione alla catena dichiarata dalla comunità |
| Prezzi pagati dall'utente | Attiva |
| Listini autorizzati (CSV) | Pronta e testata con dati di prova. Nessun listino reale disponibile |
| Open Prices | Attiva. Prima lettura dal vivo il 27 dicembre 2026: 165 prezzi salvati (Esselunga 74, Lidl 54, Coop 13, Conad 11, ALDI 7, Eurospin 6, MD 0). Solo 3 sono recenti e riguardano ingredienti delle ricette |
| Prezzi di riferimento MIMIT | Parziale: valori letti tramite ricerca web. Da riverificare: il sito ha chiuso la connessione alle nostre richieste |
| API delle catene | Assente: nessuna API o feed aperto trovato |
| Supabase (accesso, dati, prezzi notturni) | Attiva sul progetto del titolare |

## Blocchi esterni

| Che cosa manca | A che cosa serve | Chi può risolvere |
|---|---|---|
| Autorizzazione o listini di una o più catene | Prezzi, offerte e confronto reale fra supermercati | Titolare, con un accordo |
| Codice nel testo dell'email "Reset password" di Supabase | Cambiare la password dimenticata | Titolare, vedi `docs/BACKEND_SETUP.md` |
| Chiave di firma | APK definitivo e Play Store | Titolare |

## Limiti noti

- Una dieta vegana con poco tempo ha poche ricette (2 entro 30 minuti, 9 entro 45). L'app avvisa delle ripetizioni; entro 10 minuti lo
  dichiara impossibile e propone di aumentare il tempo.
- Le distanze sono in linea d'aria e partono dal centro del CAP.
- L'archivio dei negozi può contenere punti vendita chiusi o non aggiornati.
- Interfaccia solo in italiano.
- Prima di offrire l'app al pubblico servono informativa privacy e base giuridica: allergie e intolleranze sono dati sulla salute.

## Prossimi passi

1. Creare l'account dal telefono, poi chiudere le nuove registrazioni su Supabase.
2. Provare l'APK su due o tre telefoni.
3. Scrivere alle catene, oppure a un fornitore di dati, per un listino autorizzato.
4. Scegliere la licenza del codice.
