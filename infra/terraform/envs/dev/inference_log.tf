# Log ocen usługi oceny: kolejka SQS inference-log (#48; WF-C-16, U-15; etap IV, tab. 24).
#
# Producent: Lambda inference — jedna wiadomość na ocenę albo odrzucenie tekstu klienta, bez tekstu (ADR-0006,
# kontrakt contracts/pipeline/inference-log.v1). Konsument: admin-api (event-consumers, R07) zapisuje do
# obs.inference_log i pomija duplikaty po (created_at, request_id); jego uprawnienia do odbioru należą do R07.
# Wiadomości czekają 14 dni, także gdy EC2 panelu jest zatrzymane (jak job-events). Kolejka nie zależy od
# var.inference_image_tag, żeby konsument miał ją niezależnie od tego, czy Lambda istnieje.

resource "aws_sqs_queue" "inference_log_dlq" {
  name                      = "${var.project}-inference-log-dlq"
  message_retention_seconds = local.sqs_retention_s
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "inference_log" {
  name                       = "${var.project}-inference-log"
  message_retention_seconds  = local.sqs_retention_s
  receive_wait_time_seconds  = 20 # long polling
  visibility_timeout_seconds = 60
  sqs_managed_sse_enabled    = true

  # Po 5 nieudanych przetworzeniach wiadomość trafia do DLQ (alarm niżej).
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.inference_log_dlq.arn
    maxReceiveCount     = 5
  })
}

resource "aws_sqs_queue_redrive_allow_policy" "inference_log_dlq" {
  queue_url = aws_sqs_queue.inference_log_dlq.id

  redrive_allow_policy = jsonencode({
    redrivePermission = "byQueue"
    sourceQueueArns   = [aws_sqs_queue.inference_log.arn]
  })
}

# Rola Lambdy może tylko wysyłać — i tylko do tej kolejki.
data "aws_iam_policy_document" "inference_log_send" {
  statement {
    actions   = ["sqs:SendMessage"]
    resources = [aws_sqs_queue.inference_log.arn]
  }
}

resource "aws_iam_role_policy" "inference_log_send" {
  count  = local.inference_enabled ? 1 : 0
  name   = "send-inference-log"
  role   = aws_iam_role.inference[0].id
  policy = data.aws_iam_policy_document.inference_log_send.json
}

resource "aws_cloudwatch_metric_alarm" "inference_log_dlq" {
  alarm_name          = "${var.project}-inference-log-dlq-not-empty"
  alarm_description   = "Wiadomości w DLQ kolejki inference-log: wpis logu ocen nieprzetworzony 5 razy przez admin-api."
  namespace           = "AWS/SQS"
  metric_name         = "ApproximateNumberOfMessagesVisible"
  dimensions          = { QueueName = aws_sqs_queue.inference_log_dlq.name }
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 0
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
}
