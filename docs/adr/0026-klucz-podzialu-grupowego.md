# ADR-0026: Klucz podziału grupowego — hash treści próbki ludzkiej zamiast identyfikatora z bazy

- **Status:** przyjęta
- **Data:** 2026-12-05
- **Dotyczy:** ADR-0019, ADR-0020; projekt prototypu (etap IV): podrozdz. 7.7, rys. 17, U-26, U-27; harmonogram (etap V): R01, R03, R04, R05; WF-T-03, WF-T-07
- **Zastępuje częściowo:** ADR-0020, pkt 1 — tylko klucz i wzór hasha grupy; ADR-0019, pkt 7 — tylko klucz rozstrzygania remisów. Przedziały kubełków, kolejność „najpierw nowsze grupy” i pozostałe punkty obu ADR obowiązują bez zmian.

## Kontekst
ADR-0020 (pkt 1) i projekt prototypu (podrozdz. 7.7) przypisują grupę do części zbioru wzorem `h = hash(group_id, sól) mod 100`, w którym `group_id` jest identyfikatorem próbki ludzkiej w `core.sample`, nadawanym przez bazę przy wstawieniu wiersza. Taki klucz ma dwie wady:

1. Zadanie R04 dzieli holdout modelu v1 hashem grupy (U-26), zanim korpus bazowy trafi do bazy, więc identyfikatorów jeszcze nie ma.
2. Wartości `generated always as identity` zależą od kolejności importu i od instancji bazy. Ten sam korpus zaimportowany do bazy lokalnej i do bazy środowiska dev może dostać inne identyfikatory, a więc inny zbiór walidacyjny i inną rezerwę testową. Podziału nie da się wtedy odtworzyć poza jedną konkretną bazą, co osłabia reprodukowalność treningu (WF-T-07).

## Decyzja
1. **Kluczem grupy jest `text_sha256` jej próbki ludzkiej**, czyli SHA-256 tekstu znormalizowanego według reguły z kontraktu R01 (`contracts/text/`), zapisany szesnastkowo małymi literami. Próbka korpusu bazowego, ludzka albo AI, tworzy grupę jednoelementową, więc kluczem jest jej własny hash. Każda inna próbka AI powstaje w pipelinie z próbki ludzkiej (próbek AI nie dodaje administrator, ograniczenie `sample_ai_channel`), więc dziedziczy klucz po tej próbce; jej własny hash nie wpływa na podział.
2. **Wzór:** `split_bucket = U64(SHA-256(UTF-8("split-v1:" + klucz_grupy))[0..8]) mod 100`, gdzie `U64` odczytuje pierwsze 8 bajtów skrótu jako liczbę całkowitą bez znaku w kolejności od najstarszego bajtu. Prefiks `split-v1` pełni rolę soli i wersji zasady podziału.
3. **Przedziały bez zmian (ADR-0020, pkt 1):** `[0, 10)` — validation, `[10, 15)` — rezerwa testowa, `[15, 100)` — train.
4. **`core.sample.split_bucket` liczymy raz**, przy przyjęciu albo imporcie próbki, i nigdy go nie przeliczamy (U-27). Późniejsza zmiana reguły normalizacji albo wzoru nie przesuwa więc istniejących grup między częściami zbioru. Nowa wersja wzoru wymaga nowego ADR i nowej soli.
5. **Wspólne wektory testowe** (klucz grupy → kubełek) trafiają do `contracts/text/` w zadaniu R01. Implementacje w Javie (admin-api, R03) i w Pythonie (`packages/features`, R04) muszą je odtwarzać. Kubełek liczy wyłącznie aplikacja, a nie SQL, bo PostgreSQL nie ma 64-bitowych liczb całkowitych bez znaku.
6. **Remisy w selekcji puli** (ADR-0019, pkt 7) rozstrzyga ten sam klucz: grupy z tą samą pozycją w kolejności „najpierw nowsze” porządkujemy rosnąco według `SHA-256(UTF-8(sól_zasady + ":" + klucz_grupy))` w zapisie szesnastkowym małymi literami, porównywanym znak po znaku. Wynik selekcji nie zależy więc od instancji bazy, tak samo jak podział.

## Uzasadnienie
- Klucz istnieje przed zapisem do bazy, więc R04 dzieli holdout v1 bez bazy i bez czekania na import korpusu.
- Podział zależy wyłącznie od treści, więc jest identyczny w każdej bazie i przy każdym ponownym imporcie.
- `text_sha256` jest unikalny w `core.sample`, więc dwie różne grupy nie mają wspólnego klucza.
- Osiem bajtów skrótu daje liczbę z zakresu od 0 do 2^64 − 1, więc nierównomierność po operacji `mod 100` jest pomijalna. Ta sama arytmetyka jest prosta w Javie (`Long.remainderUnsigned`) i w Pythonie.

## Konsekwencje / trade-offy
- Import korpusu bazowego, R04 i admin-api muszą stosować tę samą regułę normalizacji tekstu; rozjazd wykrywają wektory testowe z R01.
- Selekcja puli (ADR-0019) i podział korzystają z jednego klucza grupy, więc ten sam korpus daje ten sam snapshot w każdej bazie; manifest snapshotu nadal utrwala wynik.
- Projekt prototypu (podrozdz. 7.7) opisuje wzór z `group_id`. Dokument etapu IV jest niezmienny, więc obowiązuje ten ADR jako decyzja nowsza.
- **Otwarte:** reguła wyboru połowy holdoutu v1 na zbiór walidacyjny artefaktu v1.1 i na `test-2026-11` (U-26). Ustala ją R04, z tym samym kluczem grupy.

## Rozważone alternatywy
| Opcja | Powód odrzucenia |
|---|---|
| `hash(group_id, sól)` (ADR-0020, pkt 1) | Wymaga importu do bazy przed R04; podział zależy od kolejności importu i instancji bazy |
| Identyfikator dokumentu z korpusu Śmigiel jako klucz | Nie istnieje dla próbek dodawanych przez administratora; dwa rodzaje kluczy w jednej zasadzie |
| Cały skrót modulo 100 zamiast pierwszych 8 bajtów | Wymaga arytmetyki dużych liczb (`BigInteger` w Javie), a nie poprawia rozkładu w zauważalny sposób |
