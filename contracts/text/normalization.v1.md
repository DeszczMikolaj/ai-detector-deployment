# Normalizacja tekstu, `text_sha256` i kubełek podziału — reguła v1

Reguła obowiązuje każdego, kto liczy `text_sha256`, `char_count` albo `split_bucket`: admin-api przy przyjęciu i imporcie próbek (Java, R03), worker VALIDATE przy ponownej kontroli hasha, import korpusu bazowego i podział holdoutu v1 (Python, R04). Rozjazd między językami psuje kontrolę duplikatów, wykluczenie zbioru testowego i podział grupowy bez żadnego błędu, dlatego obie implementacje muszą odtwarzać wektory testowe z [`vectors.v1.json`](vectors.v1.json) (U-27, ADR-0026; ryzyko 2 harmonogramu etapu V).

Implementacja referencyjna: [`packages/features/src/detector_features/text.py`](../../packages/features/src/detector_features/text.py).

## Normalizacja

Wejściem jest ciąg punktów kodowych Unicode. Kroki wykonujemy w tej kolejności:

1. **Kontrola surogatów.** Tekst z osieroconym surogatem UTF-16 (U+D800–U+DFFF bez pary) jest błędny: kod `UNPAIRED_SURROGATE`. W Javie taki tekst powstaje np. po ucięciu `String` w środku pary zastępczej.
2. **Końce wierszy.** Każde CRLF zamieniamy na LF, a potem każde pozostałe CR na LF. Obie zamiany idą od lewej do prawej, jednym przebiegiem, jak `str.replace` w Pythonie i `String.replace` w Javie.
3. **NFC.** Postać normalna Unicode NFC (`unicodedata.normalize("NFC", …)`, `java.text.Normalizer.normalize(…, Form.NFC)`).
4. **Obcięcie brzegów.** Usuwamy z początku i z końca znaki z jawnej listy: właściwość Unicode `White_Space` oraz U+FEFF, czyli U+0009–U+000D, U+0020, U+0085, U+00A0, U+1680, U+2000–U+200A, U+2028, U+2029, U+202F, U+205F, U+3000 i U+FEFF. Wnętrza tekstu nie zmieniamy: nie zwijamy odstępów, nie usuwamy znaków zerowej szerokości, nie zmieniamy wielkości liter.
5. **Pusty wynik.** Tekst pusty po krokach 1–4 jest błędny: kod `EMPTY_AFTER_NORMALIZATION`.

Lista z kroku 4 jest jawna, bo wbudowane funkcje obu języków obcinają różne znaki: `str.strip()` w Pythonie usuwa U+001C–U+001F, których nie ma we właściwości `White_Space`, a `String.strip()` w Javie nie usuwa twardych spacji U+00A0, U+2007 i U+202F. Wektory `control-not-trimmed` i `trim-nbsp` pilnują obu różnic.

## Pochodne wartości

| Wartość | Definicja | Uwaga dla Javy |
|---|---|---|
| `text_sha256` | SHA-256 bajtów UTF-8 tekstu znormalizowanego, 64 znaki szesnastkowe małymi literami (`char(64)` w bazie) | `getBytes(StandardCharsets.UTF_8)`, `HexFormat.of().formatHex(…)` |
| `char_count` | liczba punktów kodowych tekstu znormalizowanego; ten sam licznik co limit długości w API (`len()` w Pythonie) | `codePointCount(0, length())`, a nie `length()`: emoji to jeden punkt kodowy, ale dwa znaki `char` |
| `split_bucket` | `U64(SHA-256(UTF-8("split-v1:" + klucz_grupy))[0..8]) mod 100`, gdzie `U64` odczytuje pierwsze 8 bajtów skrótu jako liczbę bez znaku w kolejności od najstarszego bajtu (ADR-0026) | `Long.remainderUnsigned(ByteBuffer.wrap(digest).getLong(), 100)` |

Kluczem grupy jest `text_sha256` próbki ludzkiej grupy; próbka AI dziedziczy klucz po próbce, z której powstała. Klucz musi mieć 64 znaki szesnastkowe zapisane małymi literami, inaczej kod `INVALID_GROUP_KEY`. Przedziały kubełków: `[0, 10)` — validation, `[10, 15)` — rezerwa testowa, `[15, 100)` — train (ADR-0020). Kubełek liczymy raz, przy przyjęciu próbki, i nigdy go nie przeliczamy (U-27).

## Wektory testowe

[`vectors.v1.json`](vectors.v1.json) zawiera dwie listy:

- `normalization` — `input` oraz albo oczekiwane `normalized`, `text_sha256` i `char_count`, albo kod `error`;
- `split_bucket` — `group_key` oraz albo oczekiwany `split_bucket`, albo kod `error`.

Oczekiwany tekst znormalizowany jest wpisany ręcznie, a `text_sha256` i `char_count` są z niego policzone, więc wektory nie powtarzają po prostu wyniku implementacji referencyjnej. Znaki inne niż ASCII i polskie litery są w pliku zapisane jako `\uXXXX`, żeby niewidoczne znaki były jawne.

Testy: [`packages/features/tests/test_text.py`](../../packages/features/tests/test_text.py) sprawdza implementację w Pythonie, a `contracts/tests/test_text_vectors.py` — spójność samych wektorów. Implementacja w Javie powstaje w R03 razem z testem na tych samych wektorach.

## Zmiany reguły

Reguła jest wersjonowana. Zmiana dowolnego kroku to nowy plik `normalization.v2.md` z nowymi wektorami. Istniejące `text_sha256` i `split_bucket` w bazie zostają bez zmian, bo wartości liczymy raz przy przyjęciu próbki; nowa wersja kubełka wymaga też nowego ADR i nowej soli (ADR-0026, pkt 4).
