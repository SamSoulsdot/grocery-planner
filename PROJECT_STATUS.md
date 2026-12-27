# Stato del progetto

Aggiornato il 27 dicembre 2026. Versione 0.1.0.

## In sintesi

L'app e il motore funzionano senza server. Il backend funziona con PostgreSQL. **I prezzi reali sono pochissimi**:
le catene non offrono un accesso autorizzato e l'archivio aperto Open Prices copre poco l'Italia. I costi sono quindi quasi tutti stime,
dichiarate come tali, e il confronto fra supermercati resta spesso "dati insufficienti". L'accesso con Supabase non è stato provato su un progetto vero.

## Cicli

| Ciclo | Stato | Che cosa resta |
|---|---|---|
| 0. Fattibilità | Completato | |
| 1. App Android | Completato | |
| 2. Backend e database | Completato in locale | Prova su un progetto Supabase reale |
| 3. Ricette | Completato | 95 ricette. Una revisione umana degli allergeni è consigliata prima della pubblicazione |
| 4. Pianificazione | Completato | |
| 5. Lista della spesa | Completato | |
| 6. Supermercati | **Parziale per limiti esterni** | I sette connettori funzionano. Prezzi scarsi, offerte assenti (vedi sotto) |
| 7. Integrazione | Completato in locale | Stessa prova su Supabase del ciclo 2 |
| 8. Qualità e rilascio | Completato per l'APK di prova | Chiave di firma del titolare, prova su telefoni fisici |

## Test

Ultima esecuzione completa: 27 dicembre 2026.

| Suite | Superati | Falliti |
|---|---|---|
| Motore Android (`:core`) | 69 | 0 |
| Client e sincronizzazione (`:cloud`) | 23 | 0 |
| App su Robolectric: dati, account, sincronizzazione (MockK), percorsi completi (`:app`) | 30 | 0 |
| Backend con PostgreSQL reale | 225 | 0 |
| End-to-end: client Android, FastAPI e PostgreSQL reali, accesso simulato | 3 | 0 |

Altri controlli: Android Lint e ruff senza segnalazioni, `pip-audit` senza vulnerabilità note, nessun segreto trovato nel repository.

### Prova su emulatore (Android 14)

- **APK release** (firmato con una chiave usa e getta): configurazione iniziale, piano, lista, funzionamento senza rete, supermercati,
  sostituzione di un pasto con ricalcolo di costo e budget, avviso di budget superato con alternative.
- **Aggiornamento** da una versione precedente: piano e dati conservati.
- **APK debug**: configurazione iniziale, piano e lista.
- Nessun crash dell'app. L'emulatore non aveva accelerazione hardware, quindi i suoi tempi non dicono nulla su un telefono vero.

### Prestazioni

| Misura (computer di sviluppo) | Risultato |
|---|---|
| Primo piano dopo l'avvio | circa 105 ms (340 prima dell'ottimizzazione) |
| Piano, mediana e massimo su 144 profili diversi | 13 ms e 170 ms |
| API: catalogo completo | 21 ms, 283 kB |
| API: negozi, prodotti, prezzi, ricette | 4-7 ms |

Non provati: telefoni fisici, Supabase reale, immagine Docker del backend (mai costruita).

## Integrazioni

| Integrazione | Stato |
|---|---|
| Ricette public-domain-recipes | Attiva, inclusa nell'app |
| Punti vendita Overture Maps | Attiva, 8.818 negozi delle sette catene |
| Prodotti Open Food Facts | Parziale: 733 prodotti, associazione alla catena dichiarata dalla comunità |
| Prezzi pagati dall'utente | Attiva |
| Listini autorizzati (CSV) | Pronta e testata con dati di prova. Nessun listino reale disponibile |
| Open Prices | Attiva. Prima lettura dal vivo il 27 dicembre 2026: 165 prezzi salvati (Esselunga 74, Lidl 54, Coop 13, Conad 11, ALDI 7, Eurospin 6, MD 0). Solo 3 sono recenti e riguardano ingredienti delle ricette |
| Prezzi di riferimento MIMIT | Parziale: valori letti tramite ricerca web. Da riverificare: il sito ha chiuso la connessione alle nostre richieste |
| API delle catene | Assente: nessuna API o feed aperto trovato |
| Supabase Auth | Scritta e testata contro un server di accesso simulato |

## Blocchi esterni

| Che cosa manca | A che cosa serve | Chi può risolvere |
|---|---|---|
| Autorizzazione o listini di una o più catene | Prezzi, offerte e confronto reale fra supermercati | Titolare, con un accordo |
| Progetto Supabase | Account e sincronizzazione fra telefoni | Titolare |
| Chiave di firma | APK definitivo e Play Store | Titolare |
| Approvazione alla pubblicazione | Repository remoto `grocery-planner` | Titolare |

## Limiti noti

- Una dieta vegana con poco tempo ha poche ricette (2 entro 30 minuti, 9 entro 45). L'app avvisa delle ripetizioni; entro 10 minuti lo
  dichiara impossibile e propone di aumentare il tempo.
- Le distanze sono in linea d'aria e partono dal centro del CAP.
- L'archivio dei negozi può contenere punti vendita chiusi o non aggiornati.
- Interfaccia solo in italiano.
- Prima di offrire l'app al pubblico servono informativa privacy e base giuridica: allergie e intolleranze sono dati sulla salute.

## Prossimi passi

1. Creare il progetto Supabase e ripetere la prova end-to-end con l'accesso reale.
2. Provare l'APK su due o tre telefoni.
3. Scrivere alle catene, oppure a un fornitore di dati, per un listino autorizzato.
4. Scegliere la licenza del codice.
