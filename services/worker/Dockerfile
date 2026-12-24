# Obraz workera pipeline'u douczania w AWS Batch (ADR-0003, ADR-0010; etap IV, podrozdz. 6.5).
# Etapy VALIDATE, EXTRACT, TRAIN, EVALUATE; GENERATE (llama.cpp) ma osobny obraz — M09.
#
# Budowany z KATALOGU GŁÓWNEGO repo — kontekst musi zawierać packages/features:
#   docker build --platform linux/amd64 -f services/worker/Dockerfile -t <repo>:<tag> .
# Co trafia do kontekstu: services/worker/Dockerfile.dockerignore.
FROM python:3.12-slim

ARG SPACY_MODEL=pl_core_news_md
ARG SPACY_MODEL_VERSION=3.8.0

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PYTHONPATH=/app \
    SPACY_MODEL=${SPACY_MODEL}

WORKDIR /app
COPY services/worker/requirements.txt /app/
COPY packages/features /tmp/build/features
RUN pip install --no-cache-dir \
      -r /app/requirements.txt \
      /tmp/build/features \
      "https://github.com/explosion/spacy-models/releases/download/${SPACY_MODEL}-${SPACY_MODEL_VERSION}/${SPACY_MODEL}-${SPACY_MODEL_VERSION}-py3-none-any.whl" \
 && rm -rf /tmp/build

COPY services/worker/detector_worker/ /app/detector_worker/

# Bez roota; katalog roboczy na pliki tymczasowe etapu.
RUN useradd --system --uid 10001 --home-dir /work --create-home worker
USER worker
WORKDIR /work

# Commit, z którego zbudowano obraz (git_commit w step-result.v1); podaje go deploy.yml. Na końcu, żeby nowy commit
# nie unieważniał warstw z zależnościami.
ARG GIT_COMMIT=""
ENV GIT_COMMIT=${GIT_COMMIT}

ENTRYPOINT ["python", "-m", "detector_worker"]
