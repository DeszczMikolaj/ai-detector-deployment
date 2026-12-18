# EC2 panelu administratora: admin-api + PostgreSQL + cloudflared w Docker Compose (#45, #46; ADR-0005, ADR-0027;
# etap IV, podrozdz. 6.3 i 7.9). Wdrożenie dwuetapowe jak przy workerze: pierwszy apply tworzy repozytorium
# ECR; instancja, wolumen danych i parametry powstają dopiero przy admin_api_image_tag.
#
# Konfiguracja na instancji: Compose i skrypt ról bazy (db-init/, etap IV tab. 29) z S3 (deploy/admin/), pliki
# hosta (skrypty, jednostki systemd) z S3 (deploy/admin/host/), obraz, hasła bazy, sekret bramy i token tunelu z SSM.
# Wejście z internetu: Worker `admin` → Workers VPC → Cloudflare Tunnel (ADR-0027) — bez reguł przychodzących
# i bez Elastic IP.
# Nowa wersja obrazu albo plików = `sync-host.sh` + `systemctl reload admin` (deploy.yml), bez wymiany instancji.
#
# Zatrzymanie (U-29, #47): o 20:00 admin-api, gdy nic nie trwa (co 30 min do 01:30); o 02:00 bezwarunkowo
# EventBridge Scheduler. Kopie bazy: admin-backup.timer → backups/db/ (wygasanie: artifacts.tf, U-28).

locals {
  admin_enabled      = var.admin_api_image_tag != null
  admin_param_prefix = "/${var.project}/admin"
  admin_host_dir     = "${path.module}/../../../../services/admin-api/deploy/host"
  admin_deploy_files = {
    "docker-compose.yml"  = "${path.module}/../../../../services/admin-api/deploy/docker-compose.ec2.yml"
    "db-init/01-roles.sh" = "${path.module}/../../../../services/admin-api/db/init/01-roles.sh"
  }
}

resource "aws_ecr_repository" "admin_api" {
  name                 = "${var.project}/admin-api"
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }
}

resource "aws_ecr_lifecycle_policy" "admin_api" {
  repository = aws_ecr_repository.admin_api.name
  policy     = aws_ecr_lifecycle_policy.worker.policy
}

# --- Konfiguracja pobierana przez instancję ---

resource "aws_s3_object" "admin_deploy" {
  for_each = local.admin_deploy_files

  bucket       = aws_s3_bucket.artifacts.id
  key          = "deploy/admin/${each.key}"
  source       = each.value
  etag         = filemd5(each.value)
  content_type = "text/plain"
}

resource "aws_s3_object" "admin_host" {
  for_each = fileset(local.admin_host_dir, "**")

  bucket       = aws_s3_bucket.artifacts.id
  key          = "deploy/admin/host/${each.value}"
  source       = "${local.admin_host_dir}/${each.value}"
  etag         = filemd5("${local.admin_host_dir}/${each.value}")
  content_type = "text/plain"
}

resource "aws_ssm_parameter" "admin_api_image" {
  count = local.admin_enabled ? 1 : 0

  name  = "${local.admin_param_prefix}/api-image"
  type  = "String"
  value = "${aws_ecr_repository.admin_api.repository_url}:${var.admin_api_image_tag}"
}

# Hasła bazy: generowane w czasie apply i zapisywane tylko w SSM (atrybut write-only) — nie trafiają do stanu
# Terraformu. Baza przyjmuje je przy pierwszej inicjalizacji; rotacja = nowa wersja + zmiana hasła w bazie (M08).
# db-password: superużytkownik `postgres` (inicjalizacja i administracja, kopie); role aplikacji niżej.
ephemeral "random_password" "admin_db" {
  length  = 32
  special = false
}

resource "aws_ssm_parameter" "admin_db_password" {
  count = local.admin_enabled ? 1 : 0

  name             = "${local.admin_param_prefix}/db-password"
  type             = "SecureString"
  value_wo         = ephemeral.random_password.admin_db.result
  value_wo_version = 1
}

# Sekret bramy X-Gateway-Verify (ADR-0027 pkt 3c, #46): Worker `admin` dodaje go do każdego żądania, admin-api
# odrzuca żądania bez niego (403). Wartość write-only jak hasła bazy; Worker dostaje ją przez `wrangler secret put`
# (runbook Cloudflare, krok 8). Rotacja: dwie wartości w osobnych liniach — admin-api przyjmuje obie.
ephemeral "random_password" "admin_gateway_verify" {
  length  = 48
  special = false
}

resource "aws_ssm_parameter" "admin_gateway_verify" {
  count = local.admin_enabled ? 1 : 0

  name             = "${local.admin_param_prefix}/gateway-verify"
  type             = "SecureString"
  value_wo         = ephemeral.random_password.admin_gateway_verify.result
  value_wo_version = 1
}

# Role bazy z etapu IV (tab. 29, db/init/01-roles.sh): tai_migrator (Flyway), tai_app (aplikacja), tai_readonly.
locals {
  admin_db_roles = toset(["migrator", "app", "readonly"])
}

ephemeral "random_password" "admin_db_role" {
  for_each = local.admin_db_roles

  length  = 32
  special = false
}

resource "aws_ssm_parameter" "admin_db_role_password" {
  for_each = local.admin_enabled ? local.admin_db_roles : toset([])

  name             = "${local.admin_param_prefix}/db-${each.key}-password"
  type             = "SecureString"
  value_wo         = ephemeral.random_password.admin_db_role[each.key].result
  value_wo_version = 1
}

# --- Rola instancji ---

data "aws_iam_policy_document" "admin_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "admin" {
  name               = "${var.project}-admin-api"
  assume_role_policy = data.aws_iam_policy_document.admin_assume.json
}

# Uprawnienia aplikacji (admin_api.tf): Batch, S3, wydania Lambdy, SQS.
resource "aws_iam_role_policy" "admin_api" {
  name   = "admin-api"
  role   = aws_iam_role.admin.id
  policy = data.aws_iam_policy_document.admin_api.json
}

# Uprawnienia hosta: parametry panelu i obrazy admin-api. Pliki deploy/admin/ czyta przez ReadArtifacts.
data "aws_iam_policy_document" "admin_host" {
  statement {
    sid       = "ReadAdminParameters"
    actions   = ["ssm:GetParameter"]
    resources = ["arn:aws:ssm:${var.region}:${local.account_id}:parameter${local.admin_param_prefix}/*"]
  }

  # Kopie bazy (admin-backup.timer). Bez usuwania — wygasanie robi reguła cyklu życia bucketa.
  statement {
    sid       = "WriteDbBackups"
    actions   = ["s3:PutObject"]
    resources = ["${aws_s3_bucket.artifacts.arn}/backups/*"]
  }

  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid       = "PullAdminApiImages"
    actions   = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:BatchCheckLayerAvailability"]
    resources = [aws_ecr_repository.admin_api.arn]
  }
}

resource "aws_iam_role_policy" "admin_host" {
  name   = "admin-host"
  role   = aws_iam_role.admin.id
  policy = data.aws_iam_policy_document.admin_host.json
}

# Dostęp administracyjny przez SSM Session Manager (bez SSH) i Run Command (przeładowanie przy wdrożeniu).
resource "aws_iam_role_policy_attachment" "admin_ssm" {
  role       = aws_iam_role.admin.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_instance_profile" "admin" {
  name = "${var.project}-admin-api"
  role = aws_iam_role.admin.name
}

# --- Sieć ---

data "aws_subnet" "admin" {
  vpc_id            = data.aws_vpc.default.id
  availability_zone = var.admin_availability_zone
  default_for_az    = true
}

# Bez reguł przychodzących (ADR-0027): Cloudflare Tunnel łączy się z instancji na zewnątrz, administracja przez
# Session Manager. Wychodzące tylko to, czego używa instancja: HTTPS (ECR, S3, SSM, Docker Hub, repozytoria AL2023,
# API Cloudflare) i port 7844 tunelu (QUIC po UDP, zapasowo HTTP/2 po TCP). DNS (resolver VPC) i czas (Amazon Time
# Sync) idą na adresy link-local, których grupa zabezpieczeń nie filtruje. Nazwa i opis bez zmian — ich zmiana
# wymusza nową grupę, a ta nową instancję.
resource "aws_security_group" "admin" {
  name        = "${var.project}-admin"
  description = "Panel administratora - bez ruchu przychodzacego (Cloudflare: #46)"
  vpc_id      = data.aws_vpc.default.id

  egress {
    description = "HTTPS: ECR, S3, SSM, Docker Hub, dnf AL2023, Cloudflare API"
    from_port   = 443
    to_port     = 443
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  egress {
    description = "Cloudflare Tunnel (QUIC)"
    from_port   = 7844
    to_port     = 7844
    protocol    = "udp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  egress {
    description = "Cloudflare Tunnel (HTTP/2, zapasowo)"
    from_port   = 7844
    to_port     = 7844
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

# --- Instancja i dane ---

data "aws_ssm_parameter" "al2023" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
}

# Dane PostgreSQL poza instancją: przetrwają jej wymianę. prevent_destroy — usunięcie tylko po zmianie kodu.
resource "aws_ebs_volume" "admin_data" {
  count = local.admin_enabled ? 1 : 0

  availability_zone = var.admin_availability_zone
  size              = var.admin_data_volume_gb
  type              = "gp3"
  encrypted         = true

  tags = {
    Name = "${var.project}-admin-data"
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_instance" "admin" {
  count = local.admin_enabled ? 1 : 0

  ami                    = data.aws_ssm_parameter.al2023.insecure_value
  instance_type          = var.admin_instance_type
  subnet_id              = data.aws_subnet.admin.id
  vpc_security_group_ids = [aws_security_group.admin.id]
  iam_instance_profile   = aws_iam_instance_profile.admin.name

  # IMDSv2; limit przeskoków 2, bo admin-api w kontenerze (sieć bridge) pobiera poświadczenia roli z IMDS.
  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
  }

  root_block_device {
    volume_type = "gp3"
    volume_size = 20
    encrypted   = true
  }

  user_data = templatefile("${path.module}/templates/admin-user-data.sh.tftpl", {
    volume_id       = replace(aws_ebs_volume.admin_data[0].id, "-", "")
    compose_version = var.docker_compose_version
    region          = var.region
    bucket          = aws_s3_bucket.artifacts.id
    param_prefix    = local.admin_param_prefix
  })

  tags = {
    Name = "${var.project}-admin"
  }

  # Nowe AMI i zmiany bootstrapu nie wymieniają działającej instancji same — to świadoma decyzja (wymiana ręczna).
  lifecycle {
    ignore_changes = [ami, user_data]
  }

  depends_on = [
    aws_s3_object.admin_deploy,
    aws_s3_object.admin_host,
    aws_ssm_parameter.admin_api_image,
    aws_ssm_parameter.admin_db_password,
  ]
}

resource "aws_volume_attachment" "admin_data" {
  count = local.admin_enabled ? 1 : 0

  device_name                    = "/dev/sdf"
  volume_id                      = aws_ebs_volume.admin_data[0].id
  instance_id                    = aws_instance.admin[0].id
  stop_instance_before_detaching = true
}

# --- Zatrzymywanie (U-29, #47) ---

# admin-api zatrzymuje własną instancję (NightlyStopService) — tylko tę jedną.
data "aws_iam_policy_document" "admin_self_stop" {
  count = local.admin_enabled ? 1 : 0

  statement {
    sid       = "StopOwnInstance"
    actions   = ["ec2:StopInstances"]
    resources = [aws_instance.admin[0].arn]
  }
}

resource "aws_iam_role_policy" "admin_self_stop" {
  count = local.admin_enabled ? 1 : 0

  name   = "admin-self-stop"
  role   = aws_iam_role.admin.id
  policy = data.aws_iam_policy_document.admin_self_stop[0].json
}

# Bezpiecznik kosztu o 02:00: działa poza instancją, niezależnie od admin-api. Strefa Europe/Warsaw — zmiana czasu
# nie przesuwa godziny. Wywołanie EC2 API bezpośrednio (uniwersalny cel Schedulera), bez Lambdy.
data "aws_iam_policy_document" "admin_scheduler_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["scheduler.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [local.account_id]
    }
  }
}

resource "aws_iam_role" "admin_scheduler" {
  name               = "${var.project}-admin-stop-scheduler"
  assume_role_policy = data.aws_iam_policy_document.admin_scheduler_assume.json
}

resource "aws_iam_role_policy" "admin_scheduler" {
  count = local.admin_enabled ? 1 : 0

  name   = "stop-admin-instance"
  role   = aws_iam_role.admin_scheduler.id
  policy = data.aws_iam_policy_document.admin_self_stop[0].json
}

resource "aws_scheduler_schedule" "admin_stop" {
  count = local.admin_enabled ? 1 : 0

  name                         = "${var.project}-admin-stop"
  description                  = "Bezwarunkowe zatrzymanie EC2 panelu o 02:00 (U-29, bezpiecznik kosztu)"
  schedule_expression          = "cron(0 2 * * ? *)"
  schedule_expression_timezone = "Europe/Warsaw"

  flexible_time_window {
    mode = "OFF"
  }

  target {
    arn      = "arn:aws:scheduler:::aws-sdk:ec2:stopInstances"
    role_arn = aws_iam_role.admin_scheduler.arn
    input    = jsonencode({ InstanceIds = [aws_instance.admin[0].id] })

    retry_policy {
      maximum_retry_attempts       = 3
      maximum_event_age_in_seconds = 3600
    }
  }
}

