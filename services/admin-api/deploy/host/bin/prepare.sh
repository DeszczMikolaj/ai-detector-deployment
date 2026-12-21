#!/bin/bash
# Przed każdym startem i przeładowaniem usługi admin (#45, #46, #47, M06): Compose i skrypt ról bazy z S3,
# obraz, hasła bazy, sekret bramy i token tunelu z SSM, identyfikator instancji z IMDS (wieczorne zatrzymanie, U-29), logowanie do ECR.
set -euo pipefail
. /opt/admin/host.env
cd /opt/admin
aws s3 cp "s3://$BUCKET/deploy/admin/docker-compose.yml" docker-compose.yml --region "$REGION" --only-show-errors
rm -f Caddyfile  # Caddy usunięty w #46 (ADR-0027)
# Role bazy (etap IV, tab. 29): Postgres wykonuje skrypty z db/init tylko przy pierwszym starcie na pustym katalogu.
mkdir -p db/init
aws s3 cp "s3://$BUCKET/deploy/admin/db-init/01-roles.sh" db/init/01-roles.sh --region "$REGION" --only-show-errors
chmod 0755 db/init db/init/01-roles.sh

param() {
  aws ssm get-parameter --region "$REGION" --name "$PARAM_PREFIX/$1" --with-decryption \
    --query Parameter.Value --output text
}
image=$(param api-image)
token=$(curl -fsS -X PUT http://169.254.169.254/latest/api/token -H "X-aws-ec2-metadata-token-ttl-seconds: 60")
instance_id=$(curl -fsS -H "X-aws-ec2-metadata-token: $token" http://169.254.169.254/latest/meta-data/instance-id)

# Przypisania osobno: błąd w $(…) przerywa skrypt (set -e) tylko przy przypisaniu, nie w argumencie printf.
superuser_password=$(param db-password)
migrator_password=$(param db-migrator-password)
app_password=$(param db-app-password)
readonly_password=$(param db-readonly-password)
# Sekret bramy (#46): jedna albo dwie wartości (rotacja) w osobnych liniach → lista po przecinku dla Springa.
gateway_secrets=$(param gateway-verify | tr -s '\n' ',' | sed 's/,$//')
# Token Cloudflare Tunnel (#46): wkleja człowiek (runbook Cloudflare krok 9), nie Terraform.
cloudflared_token=$(param cloudflared-token)

umask 077
{
  printf 'API_IMAGE=%s\n' "$image"
  printf 'INSTANCE_ID=%s\n' "$instance_id"
  printf 'DB_SUPERUSER_PASSWORD=%s\n' "$superuser_password"
  printf 'TAI_MIGRATOR_PASSWORD=%s\n' "$migrator_password"
  printf 'TAI_APP_PASSWORD=%s\n' "$app_password"
  printf 'TAI_READONLY_PASSWORD=%s\n' "$readonly_password"
  printf 'GATEWAY_VERIFY_SECRETS=%s\n' "$gateway_secrets"
  printf 'CLOUDFLARED_TOKEN=%s\n' "$cloudflared_token"
} > .env
aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "${image%%/*}"
docker compose pull --quiet
