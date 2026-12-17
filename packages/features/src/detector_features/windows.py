"""Tryb okien dla długich tekstów (WF-C-05, U-30; etap IV, podrozdz. 6.2 „Tryb windows”).

Tekst dłuższy niż WHOLE_MODE_MAX_TOKENS jest oceniany oknami: ok. 300 tokenów, krok ok. 150 tokenów (sąsiednie okna
nakładają się w połowie), granice na granicach zdań, ostatnie okno kończy się na końcu tekstu. Okna są potrzebne,
bo cechy dynamiki (RQA, CRQA, NVG) są liczone na pierwszych 300 tokenach sekwencji (U-08).

Moduł dzieli JEDNĄ analizę spaCy na okna — nie uruchamia potoku ponownie. Tokeny liczy ta sama reguła co
`count_tokens` i `parse_doc`.
"""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass

from spacy.tokens import Doc

from .parsing import ParsedDoc, _is_counted, parse_doc

WHOLE_MODE_MAX_TOKENS = 800
WINDOW_TOKENS = 300
STRIDE_TOKENS = 150


@dataclass(frozen=True)
class Window:
    sentence_start: int  # indeks pierwszego zdania okna
    sentence_end: int  # indeks zdania tuż za oknem (zakres półotwarty)
    token_count: int


def sentence_token_counts(doc: Doc) -> list[int]:
    """Liczba tokenów (bez znaków białych, z interpunkcją) w każdym zdaniu analizy spaCy."""
    return [sum(1 for token in sent if _is_counted(token)) for sent in doc.sents]


def plan_windows(
    sentence_tokens: Sequence[int], window_tokens: int = WINDOW_TOKENS, stride_tokens: int = STRIDE_TOKENS
) -> list[Window]:
    """Okna z całych zdań.

    - okno zaczyna się na początku zdania i dobiera kolejne zdania, aż ma co najmniej `window_tokens` tokenów
      (zdanie dłuższe niż okno tworzy okno samo),
    - następne okno zaczyna się od pierwszego zdania leżącego co najmniej `stride_tokens` tokenów za początkiem
      poprzedniego,
    - ostatnie okno to najkrótszy koniec tekstu z co najmniej `window_tokens` tokenami, więc zawsze kończy się na
      końcu tekstu; zastępuje poprzednie okno, gdy zaczyna się mniej niż krok za nim (jeśli nie zostawi to dziury),
      więc krótszy niż `stride_tokens` może być tylko ostatni krok. Tekst krótszy niż okno = jedno okno z całości.
    """
    n = len(sentence_tokens)
    if n == 0:
        raise ValueError("tekst bez zdań")
    offsets = [0]
    for count in sentence_tokens:
        offsets.append(offsets[-1] + count)

    windows: list[Window] = []
    start = 0
    while True:
        end = start
        while end < n and offsets[end] - offsets[start] < window_tokens:
            end += 1
        if offsets[end] - offsets[start] < window_tokens:
            break  # do końca tekstu brakuje tokenów na pełne okno — ostatnie okno liczymy od końca
        windows.append(Window(start, end, offsets[end] - offsets[start]))
        if end == n:
            return windows
        following = start + 1
        while following < n and offsets[following] - offsets[start] < stride_tokens:
            following += 1
        if following >= n:
            break
        start = following

    last_start = n
    while last_start > 0 and offsets[n] - offsets[last_start] < window_tokens:
        last_start -= 1
    last = Window(last_start, n, offsets[n] - offsets[last_start])
    # Okno od końca zastępuje poprzednie, jeśli zaczyna się mniej niż krok za nim (prawie to samo okno liczone
    # dwa razy w średniej) — o ile przedostatnie okno sięga do jego początku, czyli tekst zostaje pokryty bez dziur.
    while windows and (
        windows[-1].sentence_start >= last.sentence_start
        or (
            offsets[last.sentence_start] - offsets[windows[-1].sentence_start] < stride_tokens
            and len(windows) > 1
            and windows[-2].sentence_end >= last.sentence_start
        )
    ):
        windows.pop()
    windows.append(last)
    return windows


def parse_windows(doc: Doc, windows: Sequence[Window]) -> list[ParsedDoc]:
    """`parse_doc` dla każdego okna z tej samej analizy spaCy (wycinek dokumentu z całymi zdaniami, bez ponownej analizy)."""
    sentences = list(doc.sents)
    return [
        parse_doc(doc[sentences[w.sentence_start].start : sentences[w.sentence_end - 1].end].as_doc()) for w in windows
    ]
