# Źródła fontów

Pliki WOFF2 w tym katalogu to podzbiory (latin + latin-ext, symbole interfejsu) oficjalnych wydań fontów. Odtwarza je skrypt `scripts/subset-fonts.sh` (`--check` porównuje wynik z plikami w repo). Licencja: SIL Open Font License 1.1, teksty w `OFL.txt`.

| Krój | Wydanie | Archiwum | Plik źródłowy | Wynik |
| --- | --- | --- | --- | --- |
| IBM Plex Sans 400 | [`@ibm/plex-sans@1.3.6`](https://github.com/IBM/plex/releases/tag/%40ibm%2Fplex-sans%401.3.6) | `ibm-plex-sans.zip` | `fonts/complete/ttf/IBMPlexSans-Regular.ttf` | `ibm-plex-sans-400.woff2` |
| IBM Plex Sans 600 | jw. | jw. | `fonts/complete/ttf/IBMPlexSans-SemiBold.ttf` | `ibm-plex-sans-600.woff2` |
| IBM Plex Mono 400 | [`@ibm/plex-mono@2.5.0`](https://github.com/IBM/plex/releases/tag/%40ibm%2Fplex-mono%402.5.0) | `ibm-plex-mono.zip` | `fonts/complete/ttf/IBMPlexMono-Regular.ttf` | `ibm-plex-mono-400.woff2` |
| IBM Plex Mono 500 | jw. | jw. | `fonts/complete/ttf/IBMPlexMono-Medium.ttf` | `ibm-plex-mono-500.woff2` |
| Source Serif 4 400 (Text) | [`4.005R`](https://github.com/adobe-fonts/source-serif/releases/tag/4.005R) | `source-serif-4.005_Desktop.zip` | `TTF/SourceSerif4-Regular.ttf` | `source-serif-4-400.woff2` |
| Source Serif 4 600 (Text) | jw. | jw. | `TTF/SourceSerif4-Semibold.ttf` | `source-serif-4-600.woff2` |

Source Serif 4 w wersji statycznej o rozmiarze optycznym Text (plik bez przedrostka Caption/SmText/Subhead/Display) — decyzja P04; pomiar wersji zmiennej w opisie PR.

## Sumy SHA-256

Wydania fontów nie publikują sum kontrolnych. Sumy archiwów policzono przy pobraniu z oficjalnych wydań GitHub (1.12.2026) i od tej chwili są przypięte: skrypt odrzuca archiwum o innej sumie. Sumy wyników pozwalają wykryć każdą zmianę podzbioru.

Archiwa (wejście):

```
a52bd405930040a6bfdb5c8aff67f1b7205538999986e2186d8f8895ca6a5de1  ibm-plex-sans.zip
6d23f01257663d8cc49a0d64c22ced630b79e0e2a0ac08a0da86e9a38bbc481c  ibm-plex-mono.zip
549fdb8f9a682bd06944298621404969f6de77c2e422ff3b8244a1dcd6a0c425  source-serif-4.005_Desktop.zip
```

Podzbiory (wynik, łącznie 162 KB):

```
d98c27c1fb84d9072b60eed418c646582a8adfacdf4437e38c65f0b519ffff38  ibm-plex-sans-400.woff2
1cef2009dd49ffa8dc7d4d80a48cb62454ee0063fded06552a6d03cb7b1781b0  ibm-plex-sans-600.woff2
2b7509582ad9bdc8b27209d106ab1773bea9af39102b3b06aa8a555d2fc78696  ibm-plex-mono-400.woff2
8991affc4198f9026282d71c778129962003021cada7bd5c1e77b7372c3e1a7d  ibm-plex-mono-500.woff2
7f55765aae326bbd8b320764a179130cd133dd221e7668b2d0657094582d72c8  source-serif-4-400.woff2
db5ab19c878a1218930ad182de8c9af41846fb6f0a65c50ad2b4c339e08c6608  source-serif-4-600.woff2
```

## Narzędzia

fonttools 4.69.1 i brotli 1.2.1 z `scripts/requirements-fonts.txt` (`pip install --require-hashes`, venv w `.cache/venv-fonts`). Zakres znaków i opcje `pyftsubset` — w `scripts/subset-fonts.sh`.

## Pokrycie symboli

Symbole statusu używane w interfejsie: ✓ (U+2713) jest we wszystkich krojach; ✗ (U+2717), ⚠ (U+26A0), ● (U+25CF) i ○ (U+25CB) nie występują w żadnym z trzech krojów — przeglądarka bierze je z fontu systemowego.
