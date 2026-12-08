"""Polecenia pomiaru (PO-05): szablon „temat + gatunek + długość” (samodzielny tekst AI do pary z próbką ludzką).

W M09 temat i gatunek pochodzą ze streszczenia próbki ludzkiej, a długość z jej liczby słów; w pomiarze są wpisane
ręcznie (syntetyczne, bez danych z korpusu). Cel 400 słów ≈ środek zakresu VALIDATE (300–800 tokenów spaCy).
"""

TEMPLATE = (
    "Napisz {gatunek} na temat: {temat}\n\n"
    "Tekst powinien mieć około {slowa} słów. Pisz po polsku, naturalnym stylem właściwym dla tego gatunku. "
    "Zwróć wyłącznie sam tekst, bez tytułu, wstępu i komentarza."
)

TARGET_WORDS = 400

TOPICS = [
    ("felieton do lokalnej gazety", "jak jesień zmienia rytm życia w małym mieście"),
    ("artykuł prasowy", "rada gminy przyjmuje uchwałę o wymianie oświetlenia ulicznego na energooszczędne"),
    ("opowiadanie wspomnieniowe w pierwszej osobie", "pierwsza wizyta w stolarskiej pracowni dziadka"),
    ("tekst popularnonaukowy", "wpływ regularnego ruchu na koncentrację osób pracujących przy biurku"),
    ("wpis na blogu kulinarnym", "rodzinny przepis na pierogi z kapustą i grzybami"),
    ("artykuł prasowy", "spór mieszkańców wsi o przebieg nowej linii kolejowej"),
    ("oficjalny komunikat dla czytelników", "czasowe zamknięcie biblioteki z powodu prac konserwacyjnych"),
    ("poradnik dla turystów", "przygotowanie do pierwszej zimowej wycieczki w wysokie góry"),
    ("artykuł publicystyczny", "rola sztucznej inteligencji w analizie zdjęć rentgenowskich"),
    ("opowiadanie", "poranny rejs łodzią po zamglonym jeziorze"),
]


def prompts(n: int, words: int = TARGET_WORDS) -> list[str]:
    return [TEMPLATE.format(gatunek=g, temat=t, slowa=words) for g, t in (TOPICS[i % len(TOPICS)] for i in range(n))]
