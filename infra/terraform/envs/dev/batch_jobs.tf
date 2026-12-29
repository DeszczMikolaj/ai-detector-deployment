# Definicje zadań pipeline'u douczania w AWS Batch (#39; etap IV, podrozdz. 6.5, tab. 25 i 26; ADR-0003, ADR-0010).
#
# Każdy etap: własna definicja zadania i własna rola z dostępem tylko do swoich prefiksów S3, bez poświadczeń bazy
# (zasada P1). Parametry z SubmitJob (BatchJobPort w admin-api) trafiają do polecenia przez Ref::.
# Kontrakty wejścia/wyjścia: contracts/pipeline/ (R01). Kod etapów: services/worker.
#
# Wdrożenie dwuetapowe (jak inference): najpierw repozytorium ECR i role, potem push obrazu i definicje zadań —
# powstają dopiero przy ustawionym worker_image_tag.

locals {
  worker_enabled = var.worker_image_tag != null

  # GENERATE ma własny obraz z llama.cpp (services/generator, #44); dopóki go nie ma — obraz workera.
  worker_image    = "${aws_ecr_repository.worker.repository_url}:${coalesce(var.worker_image_tag, "none")}"
  generator_image = var.generator_image_tag == null ? null : "${aws_ecr_repository.generator.repository_url}:${var.generator_image_tag}"
  step_images     = { for k in keys(local.worker_steps) : k => (k == "generate" && local.generator_image != null ? local.generator_image : local.worker_image) }

  # Digest obrazu etapu dla step-result.v1 (image_digest): tagi w ECR są niezmienne, więc tag wskazuje jeden obraz,
  # a definicja zadania zostaje przy tagu (deploy.yml odczytuje z niej bieżący tag). Worker czyta IMAGE_DIGEST.
  worker_digest    = one(data.aws_ecr_image.worker[*].image_digest)
  generator_digest = one(data.aws_ecr_image.generator[*].image_digest)
  step_digests     = { for k in keys(local.worker_steps) : k => (k == "generate" && local.generator_digest != null ? local.generator_digest : local.worker_digest) }

  # Ponowienia tylko po przerwaniu instancji Spot (statusReason "Host EC2 (instance i-…) terminated."); błąd
  # w kodzie etapu kończy job od razu (tab. 26). attempts = łączna liczba prób.
  worker_steps = {
    validate = {
      vcpus      = 2
      memory_mib = 4096
      timeout_s  = 1200
      attempts   = 2
      read       = ["runs/*/input/*", "runs/*/steps/validate/*"]
      write      = ["runs/*/steps/validate/*"]
    }
    # llama.cpp na CPU, Bielik-11B Q4 (6,7 GB wag). Pomiar PO-05 (docs/spikes/2026-12-05-generacja-na-aws.md):
    # 150–420 s na próbkę → porcja 25 próbek 1–3 h; limit 3 h (tab. 25 etapu IV zakładała 120 min).
    generate = {
      vcpus      = 8
      memory_mib = 14336
      timeout_s  = 10800
      attempts   = 5
      read       = ["runs/*/input/*", "runs/*/steps/generate/*", "llm/*", "generated/*"]
      write      = ["runs/*/steps/generate/*", "generated/*"]
    }
    extract = {
      vcpus      = 4
      memory_mib = 8192
      timeout_s  = 3600
      attempts   = 2
      read       = ["runs/*/input/*", "runs/*/steps/extract/*"]
      write      = ["runs/*/steps/extract/*"]
    }
    # Zapis do models/ — polityka bucketa i tak wymaga If-None-Match (zapis raz, ADR-0012).
    train = {
      vcpus      = 4
      memory_mib = 8192
      timeout_s  = var.batch_train_timeout_s
      attempts   = 2
      read       = ["datasets/*", "runs/*/steps/train/*"]
      write      = ["runs/*/steps/train/*", "models/*"]
    }
    # Raport ewaluacji: runs/{run_id}/evaluate/report.json (evaluation-report.v1, etap IV tab. 22) — poza prefiksem
    # steps/, bo jest wynikiem uruchomienia, a nie plikiem roboczym etapu.
    evaluate = {
      vcpus      = 2
      memory_mib = 4096
      timeout_s  = var.batch_evaluate_timeout_s
      attempts   = 2
      read       = ["models/*", "datasets/*", "runs/*/steps/evaluate/*"]
      write      = ["runs/*/steps/evaluate/*", "runs/*/evaluate/*"]
    }
  }
}

# ---------- launch template instancji Batch ----------
# IMDSv2 (tylko z tokenem) z limitem przeskoków 1. Uwaga: Batch uruchamia kontenery w sieci hosta, więc limit NIE
# odcina kontenerów od IMDS (sprawdzone self-testem 05.12) — ryzyko zaakceptowane, opis w services/worker/README.md.
# Poświadczenia do S3 kontener bierze z roli etapu (agent ECS). Dysk na obrazy, wagi LLM i pliki robocze.

resource "aws_launch_template" "batch_workers" {
  name                   = "${var.project}-batch-workers"
  description            = "AWS Batch workers: IMDSv2 only (hop limit 1), encrypted gp3 root volume"
  update_default_version = true

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  block_device_mappings {
    device_name = "/dev/xvda" # wolumen główny AMI ECS AL2023

    ebs {
      volume_size           = var.batch_root_volume_gb
      volume_type           = "gp3"
      encrypted             = true
      delete_on_termination = true
    }
  }
}

# ---------- logi i obrazy ----------

resource "aws_cloudwatch_log_group" "batch" {
  name              = "/${var.project}/batch"
  retention_in_days = 30
}

resource "aws_ecr_repository" "worker" {
  name                 = "${var.project}/worker"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }
}

resource "aws_ecr_repository" "generator" {
  name                 = "${var.project}/generator"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }
}

resource "aws_ecr_lifecycle_policy" "generator" {
  repository = aws_ecr_repository.generator.name
  policy     = aws_ecr_lifecycle_policy.worker.policy
}

# Obrazy wskazane tagami z CI (worker_image_tag, generator_image_tag); z nich digest dla IMAGE_DIGEST.
data "aws_ecr_image" "worker" {
  count = local.worker_enabled ? 1 : 0

  repository_name = aws_ecr_repository.worker.name
  image_tag       = var.worker_image_tag
}

data "aws_ecr_image" "generator" {
  count = var.generator_image_tag == null ? 0 : 1

  repository_name = aws_ecr_repository.generator.name
  image_tag       = var.generator_image_tag
}

resource "aws_ecr_lifecycle_policy" "worker" {
  repository = aws_ecr_repository.worker.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Usuwaj nieotagowane warstwy po 1 dniu"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 1
        }
        action = { type = "expire" }
      },
      {
        rulePriority = 2
        description  = "Trzymaj 10 ostatnich obrazów"
        selection = {
          tagStatus   = "any"
          countType   = "imageCountMoreThan"
          countNumber = 10
        }
        action = { type = "expire" }
      },
    ]
  })
}

# ---------- role etapów (rola zadania) ----------

data "aws_iam_policy_document" "worker_trust" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [data.aws_caller_identity.current.account_id]
    }
  }
}

resource "aws_iam_role" "worker" {
  for_each = local.worker_steps

  name               = "${var.project}-worker-${each.key}"
  description        = "AWS Batch job role for pipeline step ${each.key}: own S3 prefixes only, no database access"
  assume_role_policy = data.aws_iam_policy_document.worker_trust.json
}

data "aws_iam_policy_document" "worker" {
  for_each = local.worker_steps

  statement {
    sid       = "ReadInputs"
    actions   = ["s3:GetObject"]
    resources = [for p in each.value.read : "${aws_s3_bucket.artifacts.arn}/${p}"]
  }

  statement {
    sid       = "WriteOutputs"
    actions   = ["s3:PutObject"]
    resources = [for p in each.value.write : "${aws_s3_bucket.artifacts.arn}/${p}"]
  }

  # Listowanie tylko własnych prefiksów: brakujący obiekt daje 404 zamiast 403, a GENERATE i TRAIN sprawdzają,
  # co już jest zapisane (gotowe klucze generated/, pusty prefiks models/vN/).
  statement {
    sid       = "ListOwnPrefixes"
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.artifacts.arn]

    condition {
      test     = "StringLike"
      variable = "s3:prefix"
      values   = distinct(concat(each.value.read, each.value.write))
    }
  }
}

# Postęp etapu (job-event.v1, source = "worker") do kolejki job-events (#40).
data "aws_iam_policy_document" "worker_events" {
  statement {
    sid       = "SendJobEvents"
    actions   = ["sqs:SendMessage"]
    resources = [aws_sqs_queue.job_events.arn]
  }
}

resource "aws_iam_role_policy" "worker_events" {
  for_each = local.worker_steps

  name   = "sqs-job-events"
  role   = aws_iam_role.worker[each.key].id
  policy = data.aws_iam_policy_document.worker_events.json
}

resource "aws_iam_role_policy" "worker" {
  for_each = local.worker_steps

  name   = "s3-${each.key}"
  role   = aws_iam_role.worker[each.key].id
  policy = data.aws_iam_policy_document.worker[each.key].json
}

# ---------- definicje zadań ----------

resource "aws_batch_job_definition" "worker" {
  for_each = local.worker_enabled ? local.worker_steps : {}

  name                  = "${var.project}-${each.key}"
  type                  = "container"
  platform_capabilities = ["EC2"]
  propagate_tags        = true

  # mode: run | self-test. params_uri i run_id podaje SubmitJob; „unset” = brak wartości (worker odrzuca run).
  parameters = {
    mode       = "run"
    params_uri = "unset"
    run_id     = "unset"
  }

  timeout {
    attempt_duration_seconds = each.value.timeout_s
  }

  retry_strategy {
    attempts = each.value.attempts

    evaluate_on_exit {
      on_status_reason = "Host EC2*"
      action           = "RETRY"
    }

    evaluate_on_exit {
      on_reason = "*"
      action    = "EXIT"
    }
  }

  container_properties = jsonencode({
    image      = local.step_images[each.key]
    command    = ["--step", each.key, "--mode", "Ref::mode", "--params-uri", "Ref::params_uri", "--run-id", "Ref::run_id"]
    jobRoleArn = aws_iam_role.worker[each.key].arn
    resourceRequirements = [
      { type = "VCPU", value = tostring(each.value.vcpus) },
      { type = "MEMORY", value = tostring(each.value.memory_mib) },
    ]
    environment = [
      { name = "AWS_REGION", value = var.region },
      { name = "ARTIFACTS_BUCKET", value = aws_s3_bucket.artifacts.bucket },
      { name = "JOB_EVENTS_QUEUE_URL", value = aws_sqs_queue.job_events.url },
      { name = "IMAGE_DIGEST", value = local.step_digests[each.key] },
    ]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        "awslogs-group"         = aws_cloudwatch_log_group.batch.name
        "awslogs-stream-prefix" = each.key
      }
    }
  })

  depends_on = [aws_iam_role_policy.worker, aws_iam_role_policy.worker_events]
}
