#!/usr/bin/env bash
# Existing Tako Compose installation. Does not print or copy any credential contents.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
[[ -f .env && ! -L .env && -d secrets && ! -L secrets && -s secrets/firebase.json && ! -L secrets/firebase.json ]] || {
  echo 'Confira .env e o arquivo local secrets/firebase.json.' >&2; exit 1;
}
# Allow only the API container user and root to access this dedicated directory.
chown 10001 secrets secrets/firebase.json
chmod 700 secrets
chmod 400 secrets/firebase.json
tmp=$(mktemp .env.XXXXXXXX)
trap 'rm -f "$tmp"' EXIT
sed '/^FCM_CREDENTIALS=/d' .env >"$tmp"
printf '\nFCM_CREDENTIALS=/run/tako/firebase.json\n' >>"$tmp"
docker compose --env-file "$tmp" config --quiet
docker compose --env-file "$tmp" build api
backup=$(mktemp /root/tako-env.XXXXXXXX)
cat .env >"$backup"
echo "Backup do ambiente: $backup"
mv "$tmp" .env
docker compose up -d --force-recreate --no-deps api
curl --max-time 5 --retry 15 --retry-delay 2 --retry-all-errors -fsS http://127.0.0.1:18765/health
echo
if ! docker compose logs --tail=40 api | grep -F 'FCM: configuração local válida'; then
  echo 'Configuração não confirmada. Verifique se o JSON é de conta de serviço e se o container consegue lê-lo.' >&2
  exit 1
fi
echo 'Agora registre o dispositivo e use POST /v1/push/test no aplicativo.'
