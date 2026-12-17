# Lambda inference + API Gateway (ADR-0004). Tworzone dopiero, gdy podano var.inference_image_tag.

locals {
  inference_enabled   = var.inference_image_tag != null
  inference_name      = "${var.project}-inference"
  inference_model_uri = "s3://${aws_s3_bucket.artifacts.bucket}/models/${var.inference_model_version}/"

  # Sekret X-Origin-Verify (Worker `web` → usługa oceny, #41). Lambda czyta go z SSM w fazie init.
  inference_origin_param = "/${var.project}/inference/origin-verify"
}

# --- Rola wykonawcza Lambdy: zapis własnych logów + odczyt modeli z S3 ---

data "aws_iam_policy_document" "lambda_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["lambda.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "inference" {
  count              = local.inference_enabled ? 1 : 0
  name               = "${local.inference_name}-role"
  assume_role_policy = data.aws_iam_policy_document.lambda_assume.json
}

data "aws_iam_policy_document" "inference_logs" {
  statement {
    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["arn:aws:logs:${var.region}:${data.aws_caller_identity.current.account_id}:log-group:/aws/lambda/${local.inference_name}:*"]
  }
}

resource "aws_iam_role_policy" "inference_logs" {
  count  = local.inference_enabled ? 1 : 0
  name   = "logs"
  role   = aws_iam_role.inference[0].id
  policy = data.aws_iam_policy_document.inference_logs.json
}

# Odczyt artefaktów modeli (ADR-0012): tylko GetObject, tylko prefiks models/.
# Bez ListBucket — handler pobiera znane nazwy plików; brak pliku daje 403 zamiast 404.
data "aws_iam_policy_document" "inference_models" {
  statement {
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.artifacts.arn}/models/*"]
  }
}

resource "aws_iam_role_policy" "inference_models" {
  count  = local.inference_enabled ? 1 : 0
  name   = "read-models"
  role   = aws_iam_role.inference[0].id
  policy = data.aws_iam_policy_document.inference_models.json
}

# --- Sekret X-Origin-Verify (etap IV, 6.2; runbook Cloudflare, krok 7) ---
# Wartość generowana w czasie apply i zapisywana tylko w SSM (atrybut write-only) — nie trafia do stanu Terraformu
# ani do konfiguracji funkcji (zmienną środowiskową odczyta każda rola z ReadOnlyAccess). Worker dostaje tę samą
# wartość przez `wrangler secret put`. Rotacja: dwie wartości w osobnych liniach (handler przyjmuje obie), potem
# zostaje nowa; Terraform nie nadpisze ręcznej zmiany, dopóki nie zmieni się value_wo_version.
ephemeral "random_password" "inference_origin_verify" {
  length  = 48
  special = false
}

resource "aws_ssm_parameter" "inference_origin_verify" {
  count = local.inference_enabled ? 1 : 0

  name             = local.inference_origin_param
  type             = "SecureString"
  value_wo         = ephemeral.random_password.inference_origin_verify.result
  value_wo_version = 1
}

# Tylko ten jeden parametr; klucz aws/ssm (zarządzany przez AWS) pozwala odszyfrować go samym ssm:GetParameter.
data "aws_iam_policy_document" "inference_origin_secret" {
  statement {
    actions   = ["ssm:GetParameter"]
    resources = ["arn:aws:ssm:${var.region}:${data.aws_caller_identity.current.account_id}:parameter${local.inference_origin_param}"]
  }
}

resource "aws_iam_role_policy" "inference_origin_secret" {
  count  = local.inference_enabled ? 1 : 0
  name   = "read-origin-secret"
  role   = aws_iam_role.inference[0].id
  policy = data.aws_iam_policy_document.inference_origin_secret.json
}

# Grupa logów tworzona jawnie, żeby ustawić retencję (domyślnie logi żyją wiecznie i kosztują).
resource "aws_cloudwatch_log_group" "inference" {
  count             = local.inference_enabled ? 1 : 0
  name              = "/aws/lambda/${local.inference_name}"
  retention_in_days = var.log_retention_days
}

# --- Funkcja ---

resource "aws_lambda_function" "inference" {
  count         = local.inference_enabled ? 1 : 0
  function_name = local.inference_name
  role          = aws_iam_role.inference[0].arn

  package_type  = "Image"
  image_uri     = "${aws_ecr_repository.inference.repository_url}:${var.inference_image_tag}"
  architectures = ["x86_64"] # ts2vg ma skompilowane rozszerzenia (ADR-0005)

  memory_size = var.inference_memory_mb
  timeout     = var.inference_timeout_s
  publish     = false # wersje publikuje wyłącznie procedura wydania (ADR-0023); Terraform zmienia tylko $LATEST

  environment {
    variables = {
      INFERENCE_LOG_QUEUE_URL = aws_sqs_queue.inference_log.url
      MAX_TEXT_CHARS          = tostring(var.inference_max_text_chars)
      MODEL_URI               = local.inference_model_uri
      ORIGIN_VERIFY_PARAM     = local.inference_origin_param # nazwa parametru, nie sekret
      SHAP_METHOD             = var.inference_shap_method
    }
  }

  depends_on = [
    aws_cloudwatch_log_group.inference,
    aws_iam_role_policy.inference_logs,
    aws_iam_role_policy.inference_models,
    aws_iam_role_policy.inference_origin_secret,
    aws_iam_role_policy.inference_log_send,
    aws_ssm_parameter.inference_origin_verify,
    aws_ecr_repository_policy.inference,
  ]

  # Obraz i model należą do procedury wydania (ADR-0023, issue #51): Terraform ustawia je tylko przy
  # tworzeniu funkcji. Bez tego apply przywracałby obraz i model z kodu, nadpisując wydanie lub promocję.
  lifecycle {
    ignore_changes = [
      image_uri,
      environment[0].variables["MODEL_URI"],
      environment[0].variables["MODEL_SHA256"],
    ]
  }
}

# Alias `champion` — API zawsze woła alias, nigdy wersję bezpośrednio (ADR-0004, ADR-0012).
# Terraform tworzy alias, ale NIE przełącza go przy kolejnych `apply`. Wersje publikuje i alias przełącza
# procedura wydania (ADR-0023): przejściowo `scripts/deploy_inference.py`, docelowo admin-api (#36).
# Źródłem prawdy o obrazie, modelu i wersji championa jest AWS (alias), nie ten plik.
resource "aws_lambda_alias" "champion" {
  count            = local.inference_enabled ? 1 : 0
  name             = "champion"
  function_name    = aws_lambda_function.inference[0].function_name
  function_version = aws_lambda_function.inference[0].version

  lifecycle {
    ignore_changes = [function_version]
  }
}

# --- API Gateway (HTTP API) ---

resource "aws_apigatewayv2_api" "public" {
  count         = local.inference_enabled ? 1 : 0
  name          = "${var.project}-public-api"
  protocol_type = "HTTP"

  cors_configuration {
    allow_methods = ["POST", "OPTIONS"]
    allow_headers = ["content-type"]
    allow_origins = ["*"] # TODO: zawęzić do domeny frontendu, gdy powstanie
    max_age       = 3600
  }
}

resource "aws_apigatewayv2_integration" "inference" {
  count                  = local.inference_enabled ? 1 : 0
  api_id                 = aws_apigatewayv2_api.public[0].id
  integration_type       = "AWS_PROXY"
  integration_uri        = aws_lambda_alias.champion[0].invoke_arn
  payload_format_version = "2.0"
  timeout_milliseconds   = 29000
}

resource "aws_apigatewayv2_route" "evaluate" {
  count     = local.inference_enabled ? 1 : 0
  api_id    = aws_apigatewayv2_api.public[0].id
  route_key = "POST /evaluate"
  target    = "integrations/${aws_apigatewayv2_integration.inference[0].id}"
}

resource "aws_apigatewayv2_stage" "default" {
  count       = local.inference_enabled ? 1 : 0
  api_id      = aws_apigatewayv2_api.public[0].id
  name        = "$default"
  auto_deploy = true

  default_route_settings {
    throttling_rate_limit  = var.api_throttle_rate
    throttling_burst_limit = var.api_throttle_burst
  }
}

resource "aws_lambda_permission" "apigw" {
  count         = local.inference_enabled ? 1 : 0
  statement_id  = "AllowApiGatewayInvoke"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.inference[0].function_name
  qualifier     = aws_lambda_alias.champion[0].name
  principal     = "apigateway.amazonaws.com"
  source_arn    = "${aws_apigatewayv2_api.public[0].execution_arn}/*/*/evaluate"
}
