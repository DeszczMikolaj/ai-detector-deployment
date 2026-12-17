"""Plan okien dla długich tekstów (WF-C-05, U-30) i cechy okien z jednej analizy spaCy."""

from __future__ import annotations

import importlib.util

import numpy as np
import pytest

from detector_features import DEFAULT_SPACY_MODEL, count_tokens, features_from_parsed, load_nlp, parse_doc
from detector_features.windows import Window, parse_windows, plan_windows, sentence_token_counts

needs_model = pytest.mark.skipif(importlib.util.find_spec(DEFAULT_SPACY_MODEL) is None, reason=f"brak modelu {DEFAULT_SPACY_MODEL}")


def _check_plan(sentences: list[int], windows: list[Window]) -> None:
    offsets = np.concatenate([[0], np.cumsum(sentences)])
    assert windows[0].sentence_start == 0
    assert windows[-1].sentence_end == len(sentences)  # ostatnie okno kończy się na końcu tekstu
    for w in windows:
        assert w.token_count == offsets[w.sentence_end] - offsets[w.sentence_start]  # całe zdania
        assert w.token_count >= 300
    steps = [offsets[nxt.sentence_start] - offsets[prev.sentence_start] for prev, nxt in zip(windows, windows[1:])]
    assert all(step >= 150 for step in steps[:-1])  # krok ≥ 150 tokenów; krótszy może być tylko ostatni (okno od końca)
    assert all(step > 0 for step in steps)
    for prev, nxt in zip(windows, windows[1:]):
        assert nxt.sentence_start <= prev.sentence_end  # bez dziur między oknami


@pytest.mark.parametrize(
    "sentences",
    [
        [20] * 50,  # 1000 tokenów, równe zdania
        [17, 33, 8, 41, 25, 12, 60, 19, 22, 30] * 10,  # różne długości
        [20] * 40 + [5],  # krótki ogon — ostatnie okno liczone od końca
        [400, 20, 20, 500, 30],  # zdania dłuższe niż okno
    ],
)
def test_windows_cover_text_on_sentence_boundaries(sentences):
    _check_plan(sentences, plan_windows(sentences))


def test_equal_sentences_give_half_overlap():
    windows = plan_windows([20] * 50)
    assert [(w.sentence_start, w.sentence_end) for w in windows] == [(0, 15), (8, 23), (16, 31), (24, 39), (35, 50)]
    assert windows[-1].token_count == 300


def test_long_sentence_is_its_own_window():
    assert plan_windows([900]) == [Window(0, 1, 900)]


@needs_model
def test_window_features_come_from_one_analysis():
    nlp = load_nlp()
    text = ("Wczoraj wieczorem poszedłem do kina. Film był długi, ale bardzo ciekawy i dobrze zagrany. "
            "Po seansie rozmawialiśmy o nim jeszcze przez godzinę, siedząc w małej kawiarni na rogu ulicy. ") * 20
    doc = nlp(text)
    sentences = sentence_token_counts(doc)
    assert sum(sentences) == count_tokens(text, nlp)

    windows = plan_windows(sentences)
    parsed = parse_windows(doc, windows)
    assert [len(p.tokens) for p in parsed] == [w.token_count for w in windows]

    # Okno obejmujące cały tekst daje te same cechy co analiza całości.
    whole = parse_windows(doc, [Window(0, len(sentences), sum(sentences))])[0]
    np.testing.assert_allclose(features_from_parsed(whole), features_from_parsed(parse_doc(doc)))


def test_sequence_dynamics_use_first_300_tokens():
    # U-08: RQA, CRQA i NVG liczone na pierwszych 300 tokenach — to dlatego długie teksty idą oknami.
    from detector_features import ParsedDoc
    from detector_features.dynamics import MAX_SEQ, dynamics_features

    rng = np.random.default_rng(0)
    n = 500
    base = dict(
        tokens=[f"w{i}" for i in rng.integers(0, 40, n)],
        cases=[f"C{i}" for i in rng.integers(0, 6, n)],
        depths=[int(d) for d in rng.integers(0, 8, n)],
        pos=["NOUN"] * n,
    )
    changed = {key: list(values) for key, values in base.items()}
    changed["cases"][MAX_SEQ:] = ["X"] * (n - MAX_SEQ)
    changed["depths"][MAX_SEQ:] = [0] * (n - MAX_SEQ)
    a, b = dynamics_features(ParsedDoc(**base)), dynamics_features(ParsedDoc(**changed))
    assert MAX_SEQ == 300
    np.testing.assert_allclose(a[1:13], b[1:13])  # RQA (4), CRQA (4), NVG (4)
