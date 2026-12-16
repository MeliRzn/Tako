#!/usr/bin/env bash
# Existing Tako installation: host nginx -> loopback publication -> one Docker bridge.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
origin=${1:?Informe a origem https sem barra final}
[[ "$origin" =~ ^https://[a-zA-Z0-9.-]+$ ]] || exit 1
[[ -f .env && ! -L .env && -f compose.override.yaml ]] || { echo 'Esperava .env e compose.override.yaml da instalação existente.'; exit 1; }
container=$(docker compose ps -q api)
[[ -n "$container" && "$(docker port "$container" 8080/tcp)" == '127.0.0.1:18765' ]] || { echo 'A publicação da API não corresponde à instalação esperada.'; exit 1; }
gateway=$(docker inspect -f '{{range .NetworkSettings.Networks}}{{println .Gateway}}{{end}}' "$container")
[[ "$gateway" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo 'Confira a rede do proxy.'; exit 1; }
tmp=$(mktemp .env.XXXXXX)
trap 'rm -f "$tmp"' EXIT
sed -E '/^(PUBLIC_URL|TRUSTED_PROXY_IP)=/d' .env > "$tmp"
printf '\nPUBLIC_URL=%s\nTRUSTED_PROXY_IP=%s\n' "$origin" "$gateway" >> "$tmp"
docker compose --env-file "$tmp" config --quiet
docker compose --env-file "$tmp" build api
backup=$(mktemp /root/tako-env.XXXXXXXX)
cat .env > "$backup"
echo "Backup privado do ambiente: $backup"
mv "$tmp" .env
docker compose up -d --no-deps api
if ! curl --max-time 5 --retry 15 --retry-delay 2 --retry-all-errors -fsS http://127.0.0.1:18765/health; then
 docker compose ps api
 echo 'API não ficou pronta. Verifique docker compose logs --tail=40 api.' >&2
 exit 1
fi
printf '\n'
for path in health confirmar-email redefinir-senha; do
 curl --max-time 15 -fsS -o /dev/null -w "%{http_code} /$path\n" "$origin/$path"
done
if ! docker compose exec -T api sh -c 'test -n "$SMTP_ADDR" && test -n "$SMTP_FROM" && test -n "$SMTP_USER" && test -n "$SMTP_PASSWORD"'; then
 echo 'Atenção: configuração SMTP autenticada incompleta. Confira o .env sem compartilhar os valores.'
fi
