"""Wydanie usługi oceny: publikacja wersji Lambdy inference i bezpieczne przełączenie aliasu `champion`.

PRZEJŚCIOWE (ADR-0023, issue #51): docelowo procedurę wydania implementuje wyłącznie admin-api (#36).
Terraform nie publikuje wersji i nie zmienia obrazu ani modelu (`publish = false`, `ignore_changes`).

Z `--image-tag` skrypt najpierw publikuje wersję:
  0. UpdateFunctionCode ($LATEST, z RevisionId) → czekanie na koniec aktualizacji → MODEL_SHA256 = SHA-256
     checksums.json spod MODEL_URI (usługa oceny bez niego nie startuje, ADR-0023) → PublishVersion
     (z CodeSha256 i RevisionId — nie opublikuje cudzej zmiany). Ten sam tag co champion = wydanie
     konfiguracji: nowa wersja z konfiguracją $LATEST zmienioną przez Terraform.
Potem, dla nowej albo wskazanej wersji:
  1. wywołuje ją BEZPOŚREDNIO (z pominięciem API Gateway — klienci jej nie widzą),
     aż przejdzie cold start (pierwsze starty świeżego obrazu mogą trwać > 10 s),
  2. robi test dymny: poprawna ocena tekstu, odrzucenie pustego wejścia, oczekiwana wersja modelu
     (domyślnie z MODEL_URI tej wersji),
  3. dopiero wtedy przełącza alias `champion` (z blokadą optymistyczną RevisionId),
  4. nadaje obrazowi wersji tag `champion-N` w ECR — reguła cyklu życia nie usunie go razem
     ze zwykłymi obrazami, więc rollback do tej wersji zawsze ma obraz (ADR-0023, U-22).
Przy niepowodzeniu kroków 0–3 alias zostaje bez zmian. Rollback = ten sam skrypt z `--version <poprzednia>`.

Użycie (PowerShell, z katalogu głównego repo):
    python scripts/deploy_inference.py --image-tag abc1234   # wydanie obrazu z ECR
    python scripts/deploy_inference.py --version 5           # przełączenie na istniejącą wersję (rollback)
    python scripts/deploy_inference.py                       # najnowsza opublikowana wersja
    python scripts/deploy_inference.py --no-switch ...       # bez przełączania aliasu

Wymaga: boto3[crt] (rozszerzenie crt obsługuje sesję z `aws login`) albo kluczy w zmiennych AWS_* (export-credentials).
Uprawnienia: lambda:InvokeFunction, GetAlias, UpdateAlias, GetFunction, GetFunctionConfiguration,
ListVersionsByFunction, ecr:BatchGetImage, ecr:PutImage, a z --image-tag także UpdateFunctionCode,
UpdateFunctionConfiguration, PublishVersion i s3:GetObject na checksums.json modelu.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
import time
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import urlparse

DEFAULT_FUNCTION = "ai-text-detector-inference"
DEFAULT_ALIAS = "champion"
DEFAULT_REGION = "eu-north-1"

# Wspólny tekst kontrolny (polski, ponad 300 tokenów — inaczej 422 TEXT_TOO_SHORT); ten sam w deploy.yml i admin-api.
SMOKE_TEXT = (Path(__file__).resolve().parents[1] / "contracts" / "inference" / "smoke-text.txt").read_text(encoding="utf-8")
WARM_CALLS = 3  # ile udanych wywołań po rozgrzaniu (stabilność + czasy warm)


class DeployError(RuntimeError):
    pass


class TagError(RuntimeError):
    """Alias przełączony, ale obraz nie dostał tagu champion-N."""


@dataclass
class Invocation:
    ok: bool
    status: int | None  # statusCode z odpowiedzi handlera
    body: dict | None
    error: str | None
    seconds: float


def _event(text: str) -> dict:
    """Wywołanie bezpośrednie (IAM): bez `requestContext` i nagłówków, więc handler pomija X-Origin-Verify."""
    return {"body": json.dumps({"text": text}, ensure_ascii=False), "isBase64Encoded": False}


def invoke(client, function: str, version: str, text: str) -> Invocation:
    started = time.perf_counter()
    try:
        response = client.invoke(
            FunctionName=function,
            Qualifier=version,
            Payload=json.dumps(_event(text), ensure_ascii=False).encode("utf-8"),
        )
    except Exception as exc:  # noqa: BLE001 — np. timeout połączenia przy długim cold starcie
        return Invocation(False, None, None, f"{type(exc).__name__}: {exc}", time.perf_counter() - started)

    seconds = time.perf_counter() - started
    raw = response["Payload"].read()
    if response.get("FunctionError"):
        return Invocation(False, None, None, f"FunctionError: {raw[:300]!r}", seconds)

    payload = json.loads(raw)
    try:
        body = json.loads(payload.get("body") or "null")
    except ValueError:
        body = None
    return Invocation(payload.get("statusCode") == 200, payload.get("statusCode"), body, None, seconds)


CATEGORIES = {"human_style", "ambiguous", "ai_style"}


def check_evaluation(body: dict | None, expect_model_version: str | None) -> list[str]:
    """Najważniejsze pola odpowiedzi 200 kontraktu 1.1 (contracts/inference). Zwraca listę problemów."""
    if not isinstance(body, dict):
        return ["odpowiedź nie jest obiektem JSON"]
    problems = []
    if not str(body.get("schema_version", "")).startswith("1."):
        problems.append(f"schema_version={body.get('schema_version')!r}")
    document = body.get("document") or {}
    if document.get("category") not in CATEGORIES:
        problems.append(f"document.category={document.get('category')!r}")
    p = document.get("ai_probability")
    if not isinstance(p, (int, float)) or not 0.0 <= p <= 1.0:
        problems.append(f"document.ai_probability={p!r}")
    top = (body.get("explanation") or {}).get("top_features")
    if not isinstance(top, list) or len(top) != 5:
        problems.append("explanation.top_features nie ma 5 elementów")
    version = (body.get("model") or {}).get("version")
    if expect_model_version and version != expect_model_version:
        problems.append(f"model.version={version!r}, oczekiwano {expect_model_version!r}")
    return problems


def latest_version(client, function: str) -> str:
    versions, marker = [], None
    while True:
        kwargs = {"FunctionName": function, **({"Marker": marker} if marker else {})}
        page = client.list_versions_by_function(**kwargs)
        versions += [v["Version"] for v in page["Versions"] if v["Version"] != "$LATEST"]
        marker = page.get("NextMarker")
        if not marker:
            break
    if not versions:
        raise DeployError("Funkcja nie ma żadnej opublikowanej wersji")
    return str(max(int(v) for v in versions))


def model_version_from_uri(model_uri: str | None) -> str | None:
    """s3://bucket/models/v1/ → v1 (ostatni segment prefiksu modelu)."""
    if not model_uri:
        return None
    return model_uri.rstrip("/").rsplit("/", 1)[-1] or None


def artifact_sha256(s3, model_uri: str) -> str:
    """SHA-256 checksums.json artefaktu spod MODEL_URI — wartość MODEL_SHA256 wersji (ADR-0023)."""
    parsed = urlparse(model_uri)
    if parsed.scheme != "s3" or not parsed.netloc:
        raise DeployError(f"MODEL_URI nie jest adresem S3: {model_uri!r}")
    key = parsed.path.lstrip("/").rstrip("/") + "/checksums.json"
    return hashlib.sha256(s3.get_object(Bucket=parsed.netloc, Key=key)["Body"].read()).hexdigest()


def pin_model_sha256(client, s3, function: str, log) -> dict:
    """Ustawia w $LATEST MODEL_SHA256 artefaktu z MODEL_URI (zachowując resztę zmiennych). Zwraca konfigurację $LATEST."""
    latest = client.get_function_configuration(FunctionName=function)
    variables = dict(latest.get("Environment", {}).get("Variables", {}))
    model_uri = variables.get("MODEL_URI")
    if not model_uri:
        raise DeployError("$LATEST nie ma MODEL_URI")
    sha = artifact_sha256(s3, model_uri)
    if variables.get("MODEL_SHA256") == sha:
        log(f"  MODEL_SHA256 aktualne ({sha[:12]}…)")
        return latest
    variables["MODEL_SHA256"] = sha
    client.update_function_configuration(FunctionName=function, Environment={"Variables": variables},
                                         RevisionId=latest["RevisionId"])
    client.get_waiter("function_updated_v2").wait(FunctionName=function, WaiterConfig={"Delay": 5, "MaxAttempts": 60})
    log(f"  MODEL_SHA256 = {sha[:12]}… (checksums.json z {model_uri})")
    return client.get_function_configuration(FunctionName=function)


def publish_image(client, s3, function: str, image_tag: str, log) -> str:
    """Ustawia obraz `image_tag` w $LATEST i publikuje z niego niezmienną wersję. Zwraca jej numer."""
    current = client.get_function(FunctionName=function)
    image_uri = current["Code"]["ImageUri"]
    repository = image_uri.split("@", 1)[0] if "@" in image_uri else image_uri.rsplit(":", 1)[0]
    target_uri = f"{repository}:{image_tag}"
    log(f"0/3 Publikacja wersji z obrazu {target_uri}")

    client.update_function_code(FunctionName=function, ImageUri=target_uri,
                                RevisionId=current["Configuration"]["RevisionId"])
    client.get_waiter("function_updated_v2").wait(FunctionName=function, WaiterConfig={"Delay": 5, "MaxAttempts": 60})

    latest = pin_model_sha256(client, s3, function, log)
    if latest.get("LastUpdateStatus") != "Successful":
        raise DeployError(f"Aktualizacja $LATEST nieudana: {latest.get('LastUpdateStatusReason')}")
    published = client.publish_version(FunctionName=function, CodeSha256=latest["CodeSha256"],
                                       RevisionId=latest["RevisionId"], Description=f"image {image_tag}")
    version = published["Version"]
    client.get_waiter("published_version_active").wait(FunctionName=function, Qualifier=version,
                                                       WaiterConfig={"Delay": 5, "MaxAttempts": 60})
    log(f"  opublikowano wersję {version}")
    return version


IMAGE_MANIFEST_TYPES = [
    "application/vnd.docker.distribution.manifest.v2+json",
    "application/vnd.oci.image.manifest.v1+json",
    "application/vnd.docker.distribution.manifest.list.v2+json",
    "application/vnd.oci.image.index.v1+json",
]


def tag_champion_image(lambda_client, ecr_client, function: str, version: str, log) -> str:
    """Dokłada obrazowi wersji tag `champion-<wersja>` (tagi w ECR są niezmienne — istniejący pomijamy)."""
    code = lambda_client.get_function(FunctionName=function, Qualifier=version)["Code"]
    resolved = code["ResolvedImageUri"]  # <konto>.dkr.ecr.<region>.amazonaws.com/<repozytorium>@sha256:...
    host, _, path = resolved.partition("/")
    repository, _, digest = path.partition("@")
    registry_id = host.split(".", 1)[0]
    tag = f"champion-{version}"

    images = ecr_client.batch_get_image(registryId=registry_id, repositoryName=repository,
                                        imageIds=[{"imageDigest": digest}],
                                        acceptedMediaTypes=IMAGE_MANIFEST_TYPES)["images"]
    if not images:
        raise TagError(f"obrazu {repository}@{digest[:19]}… nie ma w ECR")
    image = images[0]
    try:
        ecr_client.put_image(registryId=registry_id, repositoryName=repository, imageTag=tag, imageDigest=digest,
                             imageManifest=image["imageManifest"],
                             imageManifestMediaType=image.get("imageManifestMediaType", IMAGE_MANIFEST_TYPES[0]))
    except (ecr_client.exceptions.ImageAlreadyExistsException, ecr_client.exceptions.ImageTagAlreadyExistsException):
        log(f"Tag ECR: obraz ma już tag {tag}")
        return tag
    log(f"Tag ECR: obraz {repository}@{digest[7:19]}… otagowany jako {tag} (chroniony przed regułą cyklu życia ECR)")
    return tag


def warm_up(client, function: str, version: str, attempts: int, wait_s: float, log) -> Invocation:
    """Wywołuje wersję, aż odpowie 200. Pierwsze próby po wdrożeniu mogą kończyć się timeoutem init."""
    for attempt in range(1, attempts + 1):
        result = invoke(client, function, version, SMOKE_TEXT)
        timing = (result.body or {}).get("timing", {}) if isinstance(result.body, dict) else {}
        log(f"  próba {attempt}/{attempts}: {'OK' if result.ok else 'błąd'} w {result.seconds:.1f} s"
            + (f", cold_start={timing.get('cold_start')}, init={timing.get('init_seconds')} s" if timing else "")
            + (f" — {result.error}" if result.error else ""))
        if result.ok:
            return result
        if attempt < attempts:
            time.sleep(wait_s)
    raise DeployError(f"Wersja {version} nie odpowiedziała poprawnie po {attempts} próbach")


def smoke_test(client, function: str, version: str, expect_model_version: str | None, log) -> None:
    for i in range(1, WARM_CALLS + 1):
        result = invoke(client, function, version, SMOKE_TEXT)
        problems = check_evaluation(result.body, expect_model_version) if result.ok else [result.error or f"status {result.status}"]
        if problems:
            raise DeployError(f"Test dymny, wywołanie {i}: " + "; ".join(problems))
        timing = result.body.get("timing", {})
        document = result.body["document"]
        log(f"  ocena {i}/{WARM_CALLS}: {document['category']} ({document['ai_probability']}), "
            f"model {result.body['model']['version']}, processing {timing.get('processing_ms')} ms")

    rejected = invoke(client, function, version, "   ")
    if rejected.status != 400:
        raise DeployError(f"Test dymny: pusty tekst powinien dać 400, jest {rejected.status} {rejected.error or ''}")
    log("  walidacja wejścia: pusty tekst → 400 OK")


def deploy(client, *, function: str, alias: str, version: str | None, expect_model_version: str | None,
           attempts: int, wait_s: float, switch: bool, image_tag: str | None = None, ecr=None, s3=None,
           log=print) -> str:
    if version and image_tag:
        raise DeployError("Podaj --version albo --image-tag, nie oba")
    if image_tag:
        if s3 is None:
            raise DeployError("--image-tag wymaga klienta S3 (MODEL_SHA256 z checksums.json)")
        target = publish_image(client, s3, function, image_tag, log)
    else:
        target = version or latest_version(client, function)
    current = client.get_alias(FunctionName=function, Name=alias)
    log(f"Alias {alias} → wersja {current['FunctionVersion']}; cel: wersja {target}")

    config = client.get_function_configuration(FunctionName=function, Qualifier=target)
    if config.get("State") != "Active":
        raise DeployError(f"Wersja {target} nie jest aktywna (State={config.get('State')})")
    model_uri = config.get("Environment", {}).get("Variables", {}).get("MODEL_URI")
    log(f"Wersja {target}: obraz {config.get('CodeSha256', '')[:12]}…, MODEL_URI={model_uri}")
    expect_model_version = expect_model_version or model_version_from_uri(model_uri)

    log("1/3 Rozgrzewanie (wywołania bezpośrednio wersji, poza API Gateway)")
    warm_up(client, function, target, attempts, wait_s, log)

    log("2/3 Test dymny")
    smoke_test(client, function, target, expect_model_version, log)

    if not switch:
        log("3/3 Pominięte (--no-switch) — alias bez zmian")
        return target
    if current["FunctionVersion"] == target:
        log(f"3/3 Alias {alias} już wskazuje wersję {target} — bez zmian")
    else:
        # RevisionId: jeśli ktoś przestawił alias w międzyczasie, AWS odrzuci zmianę zamiast ją nadpisać.
        client.update_alias(FunctionName=function, Name=alias, FunctionVersion=target,
                            RevisionId=current["RevisionId"])
        log(f"3/3 Alias {alias}: wersja {current['FunctionVersion']} → {target}")
        log(f"Rollback: python scripts/deploy_inference.py --version {current['FunctionVersion']}")

    if ecr is not None:
        try:
            tag_champion_image(client, ecr, function, target, log)
        except TagError:
            raise
        except Exception as exc:  # noqa: BLE001 — alias już przełączony; błąd tagu raportujemy osobno
            raise TagError(f"{type(exc).__name__}: {exc}") from exc
    return target


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--version", help="istniejąca wersja Lambdy (domyślnie najnowsza opublikowana)")
    parser.add_argument("--image-tag", help="tag obrazu w ECR — opublikuj z niego nową wersję i ją wydaj")
    parser.add_argument("--function", default=DEFAULT_FUNCTION)
    parser.add_argument("--alias", default=DEFAULT_ALIAS)
    parser.add_argument("--region", default=DEFAULT_REGION)
    parser.add_argument("--expect-model-version",
                        help="np. v1 — test sprawdzi model.version w odpowiedzi (domyślnie z MODEL_URI wersji)")
    parser.add_argument("--attempts", type=int, default=6, help="maks. prób rozgrzania")
    parser.add_argument("--wait", type=float, default=5.0, help="przerwa między próbami (s)")
    parser.add_argument("--no-switch", action="store_true", help="tylko rozgrzanie i test, bez przełączania aliasu")
    args = parser.parse_args(argv)

    import boto3
    from botocore.config import Config

    # read_timeout > timeout Lambdy: przy pierwszym starcie nowego obrazu init + wywołanie trwa do ~35 s.
    client = boto3.client("lambda", region_name=args.region,
                          config=Config(read_timeout=150, connect_timeout=10, retries={"max_attempts": 1}))
    ecr = boto3.client("ecr", region_name=args.region)
    s3 = boto3.client("s3", region_name=args.region)
    try:
        deploy(client, function=args.function, alias=args.alias, version=args.version,
               expect_model_version=args.expect_model_version, attempts=args.attempts, wait_s=args.wait,
               switch=not args.no_switch, image_tag=args.image_tag, ecr=ecr, s3=s3)
    except DeployError as exc:
        print(f"PRZERWANO: {exc}. Alias bez zmian.", file=sys.stderr)
        return 1
    except TagError as exc:
        print(f"UWAGA: alias przełączony, ale obraz nie dostał tagu champion-N ({exc}). "
              "Rollback do tej wersji może stracić obraz — powtórz skrypt z --version tej wersji.", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
