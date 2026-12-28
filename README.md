# Grocery Planner

Organizza i pasti della settimana partendo da budget, persone, allergie, tempo e dispensa, poi prepara la lista della spesa con
confezioni, quantità e costo previsto. App Android nativa; un progetto Supabase, facoltativo, aggiunge account e sincronizzazione.

Versione 0.4.0. Lo stato reale di ogni modulo è in [PROJECT_STATUS.md](PROJECT_STATUS.md).

## Che cosa fa

- **Piano**: da 1 a 7 giorni, da 1 a 3 pasti al giorno, calcolato sul telefono anche senza rete. Ogni pasto si cambia, blocca o salta.
- **Allergie**: vincolo assoluto. Una ricetta che contiene o potrebbe contenere un allergene indicato non viene proposta.
- **Lista**: ingredienti sommati, confezioni acquistabili, avanzi, dispensa. Si spunta, si modifica e si condivide.
- **Varietà**: 199 ricette, cucine a scelta, e le settimane nuove evitano i piatti recenti.
- **Obiettivi**: più equilibrio, proteine, fibre, vitamine, ferro o calcio, con i valori stimati per porzione.
- **Budget**: se non basta l'app lo dice e propone alternative con il costo esatto.
- **Supermercati**: 8.818 punti vendita di sette catene, con distanza dal CAP. Se ne scelgono quanti si vuole e l'app dice se conviene dividere la spesa.
- **Prezzi**: quelli verificati e quelli stimati sono sempre distinti, anche nell'aspetto.

## Che cosa non fa ancora

Le catene non offrono un accesso aperto e autorizzato a prezzi e offerte. Finché non si scrivono i prezzi pagati, o non si
importa un listino autorizzato, i costi sono **stime** e l'app non consiglia un supermercato rispetto a un altro.

## Struttura

| Cartella | Contenuto |
|---|---|
| `android/` | App (Kotlin, Compose, Room) e motore di pianificazione |
| `backend/` | Compilatore del catalogo, connettori e API REST facoltativa |
| `supabase/` | Tabelle, permessi (RLS), funzioni e aggiornamento notturno dei prezzi |
| `data/` | 199 ricette con fonte, ingredienti, valori nutrizionali, prezzi di riferimento |
| `docs/` | Documentazione |

## Documentazione

- [Installare e compilare l'app](docs/INSTALL.md)
- [Configurare Supabase](docs/BACKEND_SETUP.md)
- [Architettura](docs/ARCHITECTURE.md)
- [Fonti dei dati e licenze](docs/DATA_SOURCES.md)
- [Connettori dei supermercati](docs/CONNECTORS.md)
- [Sicurezza e dati personali](docs/SECURITY.md)
- [Novità](CHANGELOG.md)

## Licenze di terzi

Ricette da public-domain-recipes (Unlicense) e da Wikibooks (CC BY-SA 4.0, con adattamenti nella stessa licenza: vedi
[la nota](data/recipes/sources/wikibooks-it/LICENZA.md)), valori nutrizionali USDA (pubblico dominio), negozi da Overture Maps, prodotti da Open Food
Facts (ODbL), caratteri DM Sans e Cormorant Garamond (OFL), icone Material Symbols (Apache 2.0). La licenza del codice di questo progetto è ancora da scegliere: fino ad allora i diritti restano al titolare.
