"""Secondo controllo sugli allergeni, indipendente dalla mappatura degli ingredienti.

Cerca nel testo originale e nei passaggi tradotti le parole che indicano un allergene e
segnala quelle non coperte dalla scheda. Serve a intercettare errori di mappatura.
"""

from __future__ import annotations

import re

# (allergene, parole inglesi, parole italiane)
_WORDS: tuple[tuple[str, str, str], ...] = (
    ("uova", r"eggs?|yolks?|mayo\w*|egg noodles", r"uov[ao]|tuorl[oi]|album[ei]|maionese"),
    ("latte", r"butter|milk|cream|cheese|yogh?urt|parmesan|mozzarella|feta|ricotta|cheddar|ghee|buttermilk|half and half",
     r"burro|latte|panna|formaggi|formaggio|parmigiano|pecorino|mozzarell[ae]|feta|ricotta|yogurt|cheddar|grana|brie|"
     r"mascarpone|emmenthal|caciotta|caciocavallo|scamorza|besciamella|sottilett[ae]|casera|montasio|primosale"),
    ("glutine", r"flour|bread\w*|pasta|spaghetti|noodles?|penne|linguine|fettuccine|couscous|bulgur|oats?|oatmeal|soy sauce|barley|panko|tortillas?|croutons?",
     r"farina|pane|pangrattato|pan(?:e)? grattato|mollica|pasta|spaghetti|noodles|penne|linguine|fettuccine|fusilli|"
     r"maccheroni|orecchiette|malloreddus|pizzoccheri|fileja|semolino|seitan|bulgur|avena|salsa di soia|orzo"),
    ("arachidi", r"peanuts?|peanut butter", r"arachidi"),
    ("soia", r"soy|soya|tofu|miso|edamame", r"soia|tofu|miso"),
    ("pesce", r"fish|anchov\w+|tuna|salmon|cod|worcestershire|fish sauce", r"pesce|acciugh\w+|alici|tonno|salmone|merluzzo|orata|worcestershire"),
    ("crostacei", r"shrimps?|prawns?|crab|lobster", r"gamber\w+|granchio|aragosta"),
    ("molluschi", r"clams?|mussels?|squid|oysters?|octopus", r"vongole|cozze|calamari|seppi\w+|ostric\w+|polpo"),
    ("guscio", r"almonds?|walnuts?|cashews?|hazelnuts?|pistachios?|pecans?|pine nuts?", r"mandorl\w+|noci|anacardi|nocciol\w+|pistacchi"),
    ("sesamo", r"sesame|tahini", r"sesamo|tahina"),
    ("sedano", r"celery|celeriac", r"sedano"),
    ("senape", r"mustard", r"senape"),
    ("solfiti", r"wine", r"vino"),
)
# Espressioni che contengono la parola ma non l'allergene.
_HARMLESS = re.compile(
    r"coconut (?:milk|cream)|(?<=peanut )butter|butter beans?|cream of tartar|butternut|"
    r"rice flour|corn ?flour|rice noodles?|rice vinegar|corn tortillas?|eggplants?|nutmeg|"
    r"latte di cocco|burro (?=di arachidi)|farina di (?:riso|mais)|noci? moscata|noce moscata|"
    r"spaghetti di riso|spaghetti cinesi|noodles di riso|padella|wine vinegar|pasta di lucanica|a grana grossa",
    re.IGNORECASE,
)


def mentioned(text: str, *, italian: bool) -> dict[str, str]:
    """Allergeni citati nel testo, con la parola che li ha rivelati."""
    text = _HARMLESS.sub(" ", text)
    found: dict[str, str] = {}
    for allergen, english_words, italian_words in _WORDS:
        match = re.search(rf"\b(?:{italian_words if italian else english_words})\b", text, re.IGNORECASE)
        if match:
            found[allergen] = match[0]
    return found


def uncovered(text: str, declared: set[str], *, italian: bool) -> dict[str, str]:
    """Allergeni citati ma assenti dalla scheda."""
    return {a: word for a, word in mentioned(text, italian=italian).items() if a not in declared}
