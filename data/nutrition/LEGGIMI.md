# Valori nutrizionali

`usda-sr-legacy.csv` è un estratto, per 100 g di alimento crudo, di
[USDA FoodData Central, SR Legacy](https://fdc.nal.usda.gov/download-datasets) (aprile 2018), dati di pubblico dominio (CC0 1.0). I carboidrati sono
senza fibre, come nelle etichette europee.

`foods.csv` collega ogni ingrediente a un alimento USDA. `parte` è la quota che si mangia o che conta, scelta da noi; `nota` dice perché, o
avverte che l'alimento è solo simile (per esempio la fontina al posto del Montasio).

## Regole

- Senza dose nella fonte: sale, spezie, erbe e alimenti sotto 100 kcal per 100 g non si contano; olio, burro, formaggio da grattugiare, farina
  e pangrattato valgono 10 g a porzione, e l'app lo scrive. Se manca la dose di altro, la ricetta resta senza valori.
- Olio di frittura, marinate e farina per infarinare: non si sa quanto finisce nel piatto, quindi niente valori.
- I valori sono stime su ingredienti crudi. Non tengono conto di cottura, marca e assorbimento e non sono indicazioni mediche.

Per rifare l'estratto: `python -m app.catalog.nutrition <cartella dei CSV>` da `backend/`.
