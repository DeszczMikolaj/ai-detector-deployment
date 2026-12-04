output "inference_repository_url" {
  description = "Adres repozytorium ECR — cel dla `docker push`."
  value       = aws_ecr_repository.inference.repository_url
}

output "inference_function_name" {
  value = local.inference_enabled ? aws_lambda_function.inference[0].function_name : null
}

output "inference_version" {
  description = "Wersja Lambdy przy utworzeniu aliasu champion. Bieżącą wersję podaje `aws lambda get-alias` (ADR-0023)."
  value       = local.inference_enabled ? aws_lambda_alias.champion[0].function_version : null
}

output "evaluate_url" {
  description = "Publiczny endpoint oceny tekstu."
  value       = local.inference_enabled ? "${aws_apigatewayv2_stage.default[0].invoke_url}evaluate" : null
}

output "artifacts_bucket_name" {
  description = "Bucket na modele, zbiory danych i wagi LLM."
  value       = aws_s3_bucket.artifacts.bucket
}

output "inference_model_uri" {
  description = "Prefiks S3 modelu z konfiguracji początkowej funkcji. Bieżący model: MODEL_URI wersji wskazywanej przez alias champion."
  value       = local.inference_enabled ? local.inference_model_uri : null
}

output "batch_job_queues" {
  description = "Kolejki AWS Batch: spot (domyślna) i ondemand (tryb awaryjny) — ADR-0010."
  value       = { for k, q in aws_batch_job_queue.workers : k => q.arn }
}
