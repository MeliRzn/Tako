#!/usr/bin/env bash
# Executar na instalação Docker oficial. Não guarda e-mails no repositório.
set -euo pipefail
umask 077
cd /opt/tako
[[ $EUID == 0 && -f .env && ! -L .env && -f compose.override.yaml ]]
read -rp 'E-mail confirmado da conta a promover: ' email
id=$(docker compose exec -T db psql -XqAt -v ON_ERROR_STOP=1 -U tako -d tako -v email="$email" <<'SQL'
SELECT c->>'ID' FROM (SELECT convert_from(payload,'UTF8')::jsonb AS c FROM tako_credentials) a
WHERE c->>'Verified'='true' AND lower(c->>'Email')=lower(:'email');
SQL
)
[[ $id =~ ^[A-Z2-7]{26}$ ]] || { echo 'Conta verificada única não encontrada'; exit 1; }
read -rp "Conceder admin global ao ID $id? Digite SIM: " confirm
[[ $confirm == SIM ]]
old=$(sed -n 's/^TAKO_ADMINS=//p' .env)
[[ $old =~ ^[A-Z2-7,]*$ ]] || { echo 'Confira o formato de TAKO_ADMINS'; exit 1; }
[[ ,$old, != *,$id,* ]] || { echo 'Já listado'; exit 0; }
backup=$(mktemp /root/tako-before-admin.XXXXXXXX)
cat .env >"$backup"
echo "Backup: $backup"
tmp=$(mktemp .env.XXXXXXXX)
trap 'rm -f "$tmp"' EXIT
sed '/^TAKO_ADMINS=/d' .env >"$tmp"
printf '\nTAKO_ADMINS=%s%s\n' "${old:+$old,}" "$id" >>"$tmp"
docker compose --env-file "$tmp" config -q
mv "$tmp" .env
apply(){ docker compose up -d --no-build --no-deps --force-recreate api && curl -fsS --retry 15 --retry-all-errors --retry-delay 1 --max-time 4 http://127.0.0.1:18765/health; }
if ! apply; then cat "$backup" >.env; apply; exit 1; fi
