# generator — etap GENERATE (llama.cpp na CPU)

Obraz joba `ai-text-detector-generate`: oficjalny `llama-server` z llama.cpp (przypięta kompilacja) + pakiet
`detector_generator`. **Bez zaszytego modelu:** wagi pochodzą z lustra S3 (`llm/<model>/<kwantyzacja>/`, ADR-0014,
`scripts/mirror_llm.sh`), a SHA-256 sprawdzany jest przed startem (`WEIGHTS_INTEGRITY` przy niezgodności, kod 4).
Szablon czatu `llama-server` bierze z metadanych GGUF; rozumowanie modeli „thinking” wyłącza
`chat_template_kwargs.enable_thinking = false`. Serwer słucha tylko na `127.0.0.1`.

Stan: **tryb `measure` (PO-05, #44)**. Tryb `run` — porcje, kontrola jakości, cache `generated/` — powstaje w M09.

## Pomiar na dev

```bash
aws batch submit-job --job-name measure-qwen3-8b --job-queue ai-text-detector-spot \
  --job-definition ai-text-detector-generate \
  --parameters mode=measure,params_uri=s3://ai-text-detector-artifacts-366366122547-eu-north-1/llm/qwen3-8b/Q4_K_M/manifest.json,run_id=measure-qwen3-8b-1
```

Wynik: `runs/<run_id>/steps/generate/measurement.json` — typ instancji i CPU, czas pobrania i weryfikacji wag,
ładowania modelu, dla każdej z 10 próbek tokeny, tokeny/s i sekundy, podsumowanie (średnia, mediana, maksimum,
wycieki `<think>`, liczba słów względem celu 400 ±30 %, ucięcia). Szablon „temat + gatunek + długość”, tematy
syntetyczne w `detector_generator/prompts.py`. Losowanie: `--temperature`, `--top-p`, `--top-k`, `--presence-penalty`
(domyślnie zalecenia Qwen3), przekazywane przez `--container-overrides`.

## Testy

```bash
cd services/generator
pip install -r requirements.txt -r requirements-dev.txt
pytest -q
```
