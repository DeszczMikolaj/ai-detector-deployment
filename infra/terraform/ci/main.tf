# Dostęp GitHub Actions do AWS bez stałych kluczy (ADR-0017).
#
# GitHub wystawia przy każdym uruchomieniu workflowu krótkotrwały token OIDC. AWS STS wymienia go
# na tymczasowe poświadczenia roli — o ile token spełnia warunki z polityki zaufania roli
# (repozytorium, typ zdarzenia, environment). Nie ma klucza, który mógłby wyciec.
#
# Nazwy ról CI celowo NIE zaczynają się od var.project: rola wdrożeniowa zarządza rolami
# "${var.project}-*" (np. rola Lambdy), więc nie może dzięki temu zmienić samej siebie.

locals {
  account_id       = data.aws_caller_identity.current.account_id
  oidc_host        = "token.actions.githubusercontent.com"
  state_bucket     = "${var.project}-tfstate-${local.account_id}-${var.region}"
  plan_role_name   = "github-actions-${var.project}-plan"
  deploy_role_name = "github-actions-${var.project}-deploy"
  start_role_name  = "github-actions-${var.project}-admin-start"

  # Prefiks `sub` w formacie z niezmiennymi ID (GitHub, od 15.07.2026 dla nowych repozytoriów).
  github_owner   = split("/", var.github_repository)[0]
  github_repo    = split("/", var.github_repository)[1]
  github_subject = "repo:${local.github_owner}@${var.github_owner_id}/${local.github_repo}@${var.github_repository_id}"
}

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://${local.oidc_host}"
  client_id_list = ["sts.amazonaws.com"]
  # thumbprint_list pominięte: dla GitHub OIDC AWS weryfikuje certyfikat samodzielnie.
}

# ---------- rola plan: każdy PR z tego repozytorium ----------
# PR-y z forków nie dostają tokenu OIDC (GitHub nie nadaje im id-token: write), więc publiczne repo
# nie otwiera tej roli dla obcych. Uprawnienia: odczyt konta + stan Terraformu (z blokadą).

data "aws_iam_policy_document" "plan_trust" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "${local.oidc_host}:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "${local.oidc_host}:sub"
      values   = ["${local.github_subject}:pull_request"]
    }
  }
}

# Opisy ról w IAM: tylko ASCII/Latin-1 — API odrzuca polskie litery i półpauzę.
resource "aws_iam_role" "plan" {
  name                 = local.plan_role_name
  description          = "GitHub Actions: terraform plan on PRs, read-only (ADR-0017)"
  assume_role_policy   = data.aws_iam_policy_document.plan_trust.json
  max_session_duration = 3600
}

resource "aws_iam_role_policy_attachment" "plan_readonly" {
  role       = aws_iam_role.plan.name
  policy_arn = "arn:aws:iam::aws:policy/ReadOnlyAccess"
}

# terraform plan z use_lockfile zapisuje i usuwa plik blokady obok stanu.
data "aws_iam_policy_document" "plan_state_lock" {
  statement {
    sid       = "StateLockFiles"
    actions   = ["s3:PutObject", "s3:DeleteObject"]
    resources = ["arn:aws:s3:::${local.state_bucket}/envs/*.tflock"]
  }
}

resource "aws_iam_role_policy" "plan_state_lock" {
  name   = "terraform-state-lock"
  role   = aws_iam_role.plan.id
  policy = data.aws_iam_policy_document.plan_state_lock.json
}

# ---------- rola deploy: tylko job w GitHub Environment z zatwierdzeniem ----------
# Gdy job używa `environment: dev`, token ma sub = repo:<repo>:environment:dev. Environment
# w GitHubie jest ograniczony do gałęzi main i wymaga zatwierdzenia przez wskazaną osobę.

data "aws_iam_policy_document" "deploy_trust" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "${local.oidc_host}:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "${local.oidc_host}:sub"
      values   = ["${local.github_subject}:environment:${var.github_deploy_environment}"]
    }
  }
}

resource "aws_iam_role" "deploy" {
  name                 = local.deploy_role_name
  description          = "GitHub Actions: build, terraform apply envs/*, Lambda alias switch (ADR-0017)"
  assume_role_policy   = data.aws_iam_policy_document.deploy_trust.json
  max_session_duration = 3600
}

# Wszystko poza IAM i Organizations (ECR, Lambda, API Gateway, S3, CloudWatch, ...).
resource "aws_iam_role_policy_attachment" "deploy_poweruser" {
  role       = aws_iam_role.deploy.name
  policy_arn = "arn:aws:iam::aws:policy/PowerUserAccess"
}

data "aws_iam_policy_document" "deploy_iam" {
  # Terraform w envs/* tworzy role usług (np. rolę wykonawczą Lambdy) — tylko z prefiksem projektu.
  statement {
    sid = "ManageProjectRoles"

    actions = [
      "iam:CreateRole",
      "iam:DeleteRole",
      "iam:GetRole",
      "iam:UpdateRole",
      "iam:UpdateAssumeRolePolicy",
      "iam:TagRole",
      "iam:UntagRole",
      "iam:PutRolePolicy",
      "iam:GetRolePolicy",
      "iam:DeleteRolePolicy",
      "iam:ListRolePolicies",
      "iam:AttachRolePolicy",
      "iam:DetachRolePolicy",
      "iam:ListAttachedRolePolicies",
      "iam:ListInstanceProfilesForRole",
      "iam:ListRoleTags",
    ]
    resources = ["arn:aws:iam::${local.account_id}:role/${var.project}-*"]
  }

  # Profile instancji EC2 (np. workery AWS Batch, ADR-0010) — tylko z prefiksem projektu.
  statement {
    sid = "ManageProjectInstanceProfiles"

    actions = [
      "iam:CreateInstanceProfile",
      "iam:DeleteInstanceProfile",
      "iam:GetInstanceProfile",
      "iam:AddRoleToInstanceProfile",
      "iam:RemoveRoleFromInstanceProfile",
      "iam:TagInstanceProfile",
      "iam:UntagInstanceProfile",
    ]
    resources = ["arn:aws:iam::${local.account_id}:instance-profile/${var.project}-*"]
  }

  # Przekazanie roli usłudze (np. Lambda przyjmuje swoją rolę) — tylko role projektu i tylko usługom.
  statement {
    sid       = "PassProjectRolesToServices"
    actions   = ["iam:PassRole"]
    resources = ["arn:aws:iam::${local.account_id}:role/${var.project}-*"]

    # scheduler.amazonaws.com: bezpiecznik zatrzymania EC2 panelu o 02:00 (#47, U-29).
    condition {
      test     = "StringEquals"
      variable = "iam:PassedToService"
      values   = ["lambda.amazonaws.com", "batch.amazonaws.com", "ecs-tasks.amazonaws.com", "ec2.amazonaws.com", "scheduler.amazonaws.com"]
    }
  }

  # Bezpiecznik: CI nigdy nie zmienia ról CI ani zaufania do GitHuba, nawet gdyby prefiks się zgadzał.
  statement {
    sid    = "DenyChangingCiAccess"
    effect = "Deny"

    actions = [
      "iam:Attach*",
      "iam:Create*",
      "iam:Delete*",
      "iam:Detach*",
      "iam:Put*",
      "iam:Update*",
      "iam:Tag*",
      "iam:Untag*",
      "iam:AddClientIDToOpenIDConnectProvider",
      "iam:RemoveClientIDFromOpenIDConnectProvider",
    ]
    # ARN-y jako tekst, nie odwołania do zasobów: inaczej każda zmiana ról pokazuje w planie
    # pozorną zmianę tej polityki ("known after apply").
    resources = [
      "arn:aws:iam::${local.account_id}:role/${local.plan_role_name}",
      "arn:aws:iam::${local.account_id}:role/${local.deploy_role_name}",
      "arn:aws:iam::${local.account_id}:role/${local.start_role_name}",
      "arn:aws:iam::${local.account_id}:oidc-provider/${local.oidc_host}",
    ]
  }
}

resource "aws_iam_role_policy" "deploy_iam" {
  name   = "project-roles-only"
  role   = aws_iam_role.deploy.id
  policy = data.aws_iam_policy_document.deploy_iam.json
}

# ---------- rola admin-start: uruchomienie zatrzymanego EC2 panelu (ADR-0027 pkt 4, U-32, #46) ----------
# Workflow admin-start.yml (link na stronie 503 Workera `admin`) — tylko z gałęzi main, bez zatwierdzania (panel ma
# ruszyć od razu). Jedyne działanie zmieniające stan: ec2:StartInstances na instancji z tagiem Name panelu; bez Stop,
# Terminate i zmian konfiguracji. Warunek po tagu zamiast ID: wymiana instancji nie wymaga zmian w tym stacku.
# Ograniczenie: każdy workflow z main może przyjąć tę rolę (AWS nie sprawdza job_workflow_ref) — przy tym zakresie
# uprawnień akceptowalne.

data "aws_iam_policy_document" "admin_start_trust" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "${local.oidc_host}:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "${local.oidc_host}:sub"
      values   = ["${local.github_subject}:ref:refs/heads/main"]
    }
  }
}

resource "aws_iam_role" "admin_start" {
  name                 = local.start_role_name
  description          = "GitHub Actions: start the stopped admin panel EC2 instance only (ADR-0027, U-32)"
  assume_role_policy   = data.aws_iam_policy_document.admin_start_trust.json
  max_session_duration = 3600
}

data "aws_iam_policy_document" "admin_start" {
  statement {
    sid       = "StartAdminInstance"
    actions   = ["ec2:StartInstances"]
    resources = ["arn:aws:ec2:${var.region}:${local.account_id}:instance/*"]

    condition {
      test     = "StringEquals"
      variable = "aws:ResourceTag/Name"
      values   = ["${var.project}-admin"]
    }
  }

  statement {
    sid       = "FindAndWatchInstance"
    actions   = ["ec2:DescribeInstances"]
    resources = ["*"] # DescribeInstances nie obsługuje uprawnień na poziomie zasobu
  }
}

resource "aws_iam_role_policy" "admin_start" {
  name   = "start-admin-instance"
  role   = aws_iam_role.admin_start.id
  policy = data.aws_iam_policy_document.admin_start.json
}
