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

output "worker_repository_url" {
  description = "Repozytorium ECR obrazu workera pipeline'u."
  value       = aws_ecr_repository.worker.repository_url
}

output "worker_job_definitions" {
  description = "Definicje zadań etapów pipeline'u (nazwa:rewizja); puste, dopóki nie ma worker_image_tag."
  value       = { for k, d in aws_batch_job_definition.worker : k => "${d.name}:${d.revision}" }
}

output "job_events_queue_url" {
  description = "Kolejka SQS job-events: zmiany stanu jobów Batch (EventBridge) i postęp workerów (#40)."
  value       = aws_sqs_queue.job_events.url
}

output "job_events_dlq_url" {
  description = "DLQ kolejki job-events (alarm ai-text-detector-job-events-dlq-not-empty)."
  value       = aws_sqs_queue.job_events_dlq.url
}

output "inference_log_queue_url" {
  description = "Kolejka SQS inference-log: log ocen usługi oceny bez tekstu klienta (#48)."
  value       = aws_sqs_queue.inference_log.url
}

output "inference_log_dlq_url" {
  description = "DLQ kolejki inference-log (alarm ai-text-detector-inference-log-dlq-not-empty)."
  value       = aws_sqs_queue.inference_log_dlq.url
}

output "generator_repository_url" {
  description = "Repozytorium ECR obrazu GENERATE (llama.cpp)."
  value       = aws_ecr_repository.generator.repository_url
}

output "admin_repository_url" {
  description = "Repozytorium ECR obrazu admin-api."
  value       = aws_ecr_repository.admin_api.repository_url
}

output "admin_instance_id" {
  description = "Instancja panelu administratora (Session Manager, przeładowanie przy wdrożeniu); null bez admin_api_image_tag."
  value       = one(aws_instance.admin[*].id)
}

output "admin_public_ip" {
  description = "Elastic IP panelu (rekord DNS w Cloudflare, #46)."
  value       = one(aws_eip.admin[*].public_ip)
}

