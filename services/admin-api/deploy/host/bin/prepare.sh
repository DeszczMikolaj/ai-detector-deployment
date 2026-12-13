#!/bin/bash
# Przed każdym startem i przeładowaniem usługi admin (#45, #47): Compose i Caddyfile z S3, obraz i hasło bazy
# z SSM, identyfikator instancji z IMDS (wieczorne zatrzymanie, U-29), logowanie do ECR, pobranie obrazów.
set -euo pipefail
. /opt/admin/host.env
cd /opt/admin
aws s3 cp "s3://$BUCKET/deploy/admin/docker-compose.yml" docker-compose.yml --region "$REGION" --only-show-errors
aws s3 cp "s3://$BUCKET/deploy/admin/Caddyfile" Caddyfile --region "$REGION" --only-show-errors
image=$(aws ssm get-parameter --region "$REGION" --name "$PARAM_PREFIX/api-image" --query Parameter.Value --output text)
password=$(aws ssm get-parameter --region "$REGION" --name "$PARAM_PREFIX/db-password" --with-decryption \
             --query Parameter.Value --output text)
token=$(curl -fsS -X PUT http://169.254.169.254/latest/api/token -H "X-aws-ec2-metadata-token-ttl-seconds: 60")
instance_id=$(curl -fsS -H "X-aws-ec2-metadata-token: $token" http://169.254.169.254/latest/meta-data/instance-id)
umask 077
printf 'API_IMAGE=%s\nDB_USER=detector_app\nDB_PASSWORD=%s\nINSTANCE_ID=%s\n' "$image" "$password" "$instance_id" > .env
aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "${image%%/*}"
docker compose pull --quiet
