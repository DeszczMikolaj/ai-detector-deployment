# Zdarzenia jobów pipeline'u (#40; ADR-0013, U-29; etap IV, podrozdz. 6.5 i tab. 26).
#
# Kolejka job-events niesie dwa formaty (kontrakt job-event.v1, R01): zmiany stanu jobów z EventBridge
# (source = "aws.batch", surowe zdarzenie AWS) i postęp od workerów (source = "worker"). Koniec etapu wyznacza Batch
# (SUCCEEDED + plik wyniku w S3); zdarzenia czekają w kolejce 14 dni, także gdy EC2 panelu jest zatrzymane.
# Kolejka standardowa, nie FIFO: konsument (admin-api, event-consumers) deduplikuje po event_id i zmienia stan joba
# tylko naprzód.

locals {
  sqs_retention_s = 14 * 24 * 3600
}

# ---------- kolejki ----------

resource "aws_sqs_queue" "job_events_dlq" {
  name                      = "${var.project}-job-events-dlq"
  message_retention_seconds = local.sqs_retention_s
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "job_events" {
  name                       = "${var.project}-job-events"
  message_retention_seconds  = local.sqs_retention_s
  receive_wait_time_seconds  = 20 # long polling
  visibility_timeout_seconds = 60
  sqs_managed_sse_enabled    = true

  # Po 5 nieudanych przetworzeniach wiadomość trafia do DLQ (alarm niżej).
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.job_events_dlq.arn
    maxReceiveCount     = 5
  })
}

resource "aws_sqs_queue_redrive_allow_policy" "job_events_dlq" {
  queue_url = aws_sqs_queue.job_events_dlq.id

  redrive_allow_policy = jsonencode({
    redrivePermission = "byQueue"
    sourceQueueArns   = [aws_sqs_queue.job_events.arn]
  })
}

# ---------- EventBridge: zmiany stanu jobów → job-events ----------

resource "aws_cloudwatch_event_rule" "batch_job_state" {
  name        = "${var.project}-batch-job-state"
  description = "AWS Batch job state changes in project queues -> SQS job-events"

  event_pattern = jsonencode({
    source        = ["aws.batch"]
    "detail-type" = ["Batch Job State Change"]
    detail = {
      jobQueue = [for q in aws_batch_job_queue.workers : q.arn]
    }
  })
}

resource "aws_cloudwatch_event_target" "batch_job_state" {
  rule = aws_cloudwatch_event_rule.batch_job_state.name
  arn  = aws_sqs_queue.job_events.arn

  # Zdarzenie, którego EventBridge nie dostarczy po ponowieniach, też trafia do DLQ.
  dead_letter_config {
    arn = aws_sqs_queue.job_events_dlq.arn
  }
}

# Zapis do kolejek tylko z tej reguły; workery i admin-api mają uprawnienia w swoich rolach.
data "aws_iam_policy_document" "job_events_from_eventbridge" {
  for_each = {
    job_events = aws_sqs_queue.job_events.arn
    dlq        = aws_sqs_queue.job_events_dlq.arn
  }

  statement {
    sid       = "EventBridgeBatchJobState"
    actions   = ["sqs:SendMessage"]
    resources = [each.value]

    principals {
      type        = "Service"
      identifiers = ["events.amazonaws.com"]
    }

    condition {
      test     = "ArnEquals"
      variable = "aws:SourceArn"
      values   = [aws_cloudwatch_event_rule.batch_job_state.arn]
    }
  }
}

resource "aws_sqs_queue_policy" "job_events" {
  queue_url = aws_sqs_queue.job_events.id
  policy    = data.aws_iam_policy_document.job_events_from_eventbridge["job_events"].json
}

resource "aws_sqs_queue_policy" "job_events_dlq" {
  queue_url = aws_sqs_queue.job_events_dlq.id
  policy    = data.aws_iam_policy_document.job_events_from_eventbridge["dlq"].json
}

# ---------- alarmy (bez akcji — stan w konsoli CloudWatch) ----------

resource "aws_cloudwatch_metric_alarm" "job_events_dlq" {
  alarm_name          = "${var.project}-job-events-dlq-not-empty"
  alarm_description   = "Wiadomości w DLQ kolejki job-events: zdarzenie nieprzetworzone 5 razy albo niedostarczone przez EventBridge."
  namespace           = "AWS/SQS"
  metric_name         = "ApproximateNumberOfMessagesVisible"
  dimensions          = { QueueName = aws_sqs_queue.job_events_dlq.name }
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 0
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
}

# Batch nie ma metryki „czas w RUNNABLE”, ale kolejki anulują job zablokowany tam ponad batch_runnable_timeout_s
# (job_state_time_limit_action, batch.tf). Batch zapisuje wtedy statusReason w postaci
#   "Canceled by JobStateTimeLimit action due to reason: MISCONFIGURATION:COMPUTE_ENVIRONMENT_MAX_RESOURCE"
# (albo z CAPACITY:…), więc dopasowanie idzie po stałym początku tego tekstu — łapie oba powody. Alarm patrzy na
# liczbę dopasowań, a log grupy pokazuje, których jobów dotyczyły.
resource "aws_cloudwatch_event_rule" "batch_job_stuck" {
  name        = "${var.project}-batch-job-stuck"
  description = "Jobs cancelled after being stuck in RUNNABLE (capacity or misconfiguration)"

  event_pattern = jsonencode({
    source        = ["aws.batch"]
    "detail-type" = ["Batch Job State Change"]
    detail = {
      jobQueue     = [for q in aws_batch_job_queue.workers : q.arn]
      status       = ["FAILED"]
      statusReason = [{ prefix = "Canceled by JobStateTimeLimit action" }]
    }
  })
}

resource "aws_cloudwatch_log_group" "batch_job_stuck" {
  name              = "/aws/events/${var.project}-batch-job-stuck"
  retention_in_days = 30
}

data "aws_iam_policy_document" "batch_job_stuck_logs" {
  statement {
    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["${aws_cloudwatch_log_group.batch_job_stuck.arn}:*"]

    principals {
      type        = "Service"
      identifiers = ["events.amazonaws.com", "delivery.logs.amazonaws.com"]
    }
  }
}

resource "aws_cloudwatch_log_resource_policy" "batch_job_stuck" {
  policy_name     = "${var.project}-batch-job-stuck"
  policy_document = data.aws_iam_policy_document.batch_job_stuck_logs.json
}

resource "aws_cloudwatch_event_target" "batch_job_stuck" {
  rule = aws_cloudwatch_event_rule.batch_job_stuck.name
  arn  = aws_cloudwatch_log_group.batch_job_stuck.arn
}

resource "aws_cloudwatch_metric_alarm" "batch_job_stuck" {
  alarm_name          = "${var.project}-batch-job-stuck"
  alarm_description   = "Job anulowany po ${var.batch_runnable_timeout_s} s w RUNNABLE (brak pojemności lub błędna konfiguracja). Szczegóły: log grupy ${aws_cloudwatch_log_group.batch_job_stuck.name}."
  namespace           = "AWS/Events"
  metric_name         = "MatchedEvents"
  dimensions          = { RuleName = aws_cloudwatch_event_rule.batch_job_stuck.name }
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 0
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
}
