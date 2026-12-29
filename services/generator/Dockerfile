# Obraz etapu GENERATE: llama.cpp na CPU + klient S3 (ADR-0001, ADR-0010, ADR-0014; #44, M09).
# Bez zaszytego modelu — wagi z lustra S3 według manifestu/parametrów, weryfikowane SHA-256 przed startem.
#
# Budowany z KATALOGU GŁÓWNEGO repo:
#   docker build --platform linux/amd64 -f services/generator/Dockerfile -t <repo>:<tag> .
#
# Baza: oficjalny obraz serwera llama.cpp, przypięty numerem kompilacji (zmiana = świadoma aktualizacja i nowy
# pomiar PO-05). Obraz CPU wybiera wariant instrukcji (AVX2/AVX-512) w czasie działania.
FROM ghcr.io/ggml-org/llama.cpp:server-b9603

USER root
RUN apt-get update \
 && apt-get install -y --no-install-recommends python3 python3-pip \
 && rm -rf /var/lib/apt/lists/*

COPY services/generator/requirements.txt /opt/generator/requirements.txt
RUN pip3 install --no-cache-dir --break-system-packages -r /opt/generator/requirements.txt \
 || pip3 install --no-cache-dir -r /opt/generator/requirements.txt

COPY services/generator/detector_generator/ /opt/generator/detector_generator/

# Biblioteki llama.cpp leżą obok binarki w /app; obraz bazowy znajduje je tylko przy WORKDIR /app.
ENV LD_LIBRARY_PATH=/app \
    PYTHONPATH=/opt/generator \
    PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1

# Bez roota (świadomy skrót z IMDS opisany w services/worker/README.md zakłada workery bez roota).
RUN useradd --system --uid 10001 --home-dir /work --create-home generator
USER generator
WORKDIR /work

# Commit, z którego zbudowano obraz (git_commit w step-result.v1); podaje go deploy.yml. Na końcu, żeby nowy commit
# nie unieważniał warstw z zależnościami.
ARG GIT_COMMIT=""
ENV GIT_COMMIT=${GIT_COMMIT}

ENTRYPOINT ["python3", "-m", "detector_generator"]
