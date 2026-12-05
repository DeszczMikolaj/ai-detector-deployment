# Uprawnienia admin-api (etap IV, podrozdz. 6.3; issues #38, #36). Na razie sam dokument polityki — bez zasobów
# w AWS. Rolę instancji EC2 i podpięcie tej polityki dodaje M06 (#45). Kolejka inference-log — M07.

locals {
  account_id         = data.aws_caller_identity.current.account_id
  inference_fn_arn   = "arn:aws:lambda:${var.region}:${local.account_id}:function:${local.inference_name}"
  batch_job_defs_arn = "arn:aws:batch:${var.region}:${local.account_id}:job-definition/${var.project}-*"
}

data "aws_iam_policy_document" "admin_api" {
  # Zlecanie jobów pipeline'u tylko na kolejkach i definicjach zadań projektu.
  statement {
    sid       = "SubmitPipelineJobs"
    actions   = ["batch:SubmitJob"]
    resources = concat([for q in aws_batch_job_queue.workers : q.arn], [local.batch_job_defs_arn])
  }

  statement {
    sid       = "TerminatePipelineJobs"
    actions   = ["batch:TerminateJob"]
    resources = ["arn:aws:batch:${var.region}:${local.account_id}:job/*"]
  }

  # Zapis tylko do runs/ i datasets/ (datasets/ — bez usuwania i nadpisywania wymusza polityka bucketa).
  statement {
    sid     = "WriteRunsAndDatasets"
    actions = ["s3:PutObject"]

    resources = [
      "${aws_s3_bucket.artifacts.arn}/runs/*",
      "${aws_s3_bucket.artifacts.arn}/datasets/*",
    ]
  }

  statement {
    sid       = "ReadArtifacts"
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.artifacts.arn}/*"]
  }

  # ListBucket: brakujący obiekt daje 404 (ArtifactNotFoundException), a nie 403.
  statement {
    sid       = "ListArtifacts"
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.artifacts.arn]
  }

  # Odczyt aliasu champion i konfiguracji jego wersji — uzgadnianie z rejestrem (zasada P7).
  statement {
    sid       = "ReadInferenceChampion"
    actions   = ["lambda:GetAlias", "lambda:GetFunction", "lambda:GetFunctionConfiguration"]
    resources = [local.inference_fn_arn, "${local.inference_fn_arn}:*"]
  }

  # Procedura wydania (ADR-0023, ADR-0025): $LATEST → nowa wersja → test dymny na wersji → alias.
  statement {
    sid = "ReleaseInference"

    actions = [
      "lambda:UpdateFunctionCode",
      "lambda:UpdateFunctionConfiguration",
      "lambda:PublishVersion",
      "lambda:InvokeFunction",
      "lambda:UpdateAlias",
    ]

    resources = [local.inference_fn_arn, "${local.inference_fn_arn}:*"]
  }

  # UpdateFunctionCode wymaga od wywołującego odczytu obrazu; tag champion-N to PutImage z tym samym manifestem.
  statement {
    sid       = "InferenceImages"
    actions   = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:PutImage"]
    resources = [aws_ecr_repository.inference.arn]
  }

  # Konsument zdarzeń jobów (event-consumers, #40): odbiór, usunięcie po przetworzeniu, podgląd DLQ.
  statement {
    sid = "ConsumeJobEvents"

    actions = [
      "sqs:ReceiveMessage",
      "sqs:DeleteMessage",
      "sqs:ChangeMessageVisibility",
      "sqs:GetQueueAttributes",
    ]

    resources = [aws_sqs_queue.job_events.arn, aws_sqs_queue.job_events_dlq.arn]
  }
}
