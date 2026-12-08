"""Generacja tekstów AI lokalnym LLM (llama.cpp na CPU) w AWS Batch — etap GENERATE (ADR-0001, ADR-0010, ADR-0014).

Obraz nie ma zaszytego modelu: wagi i ich SHA-256 przychodzą z parametrów (manifest lustra `llm/…/manifest.json`,
docelowo `job-params.v1`, sekcja generate.generator). Szablon czatu bierze llama-server z metadanych GGUF.
"""
