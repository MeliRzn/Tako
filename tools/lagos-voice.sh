#!/usr/bin/env bash
# Instalação específica da VM LagosHost. Executar como root, sem xtrace.
set +x
set -euo pipefail
umask 077
[[ $EUID == 0 ]]
host=voz.lagoshost.com.br
ip=45.190.208.40
base=/opt/lagoshost/livekit
web=/var/www/lagoshost-voice-acme
site=/etc/nginx/sites-available/$host
link=/etc/nginx/sites-enabled/$host
cert=/etc/letsencrypt/live/$host
stop(){ echo "$*" >&2; exit 1; }
exec 9>/run/lagos-voice.lock
flock -n 9 || stop 'Instalação já em execução'
if [[ ${1:-} == tako ]]; then
  curl -fsS --max-time 8 "https://$host/" >/dev/null
  cd /opt/tako
  [[ -f .env && ! -L .env && -f compose.override.yaml && -s $base/tako.env ]] || stop 'Confira instalação e override'
  if grep -Eq '^LIVEKIT_(URL|KEY|SECRET)=.+' .env; then stop 'LiveKit já definido; não sobrescrevi'; fi
  backup=$(mktemp /root/tako-before-voice.XXXXXXXX)
  cat .env >"$backup"
  echo "Backup: $backup"
  apply(){ docker compose config -q && docker compose up -d --no-deps --no-build --force-recreate api && curl -fsS --retry 15 --retry-connrefused --retry-all-errors --retry-delay 1 --max-time 3 http://127.0.0.1:18765/health; }
  tmp=$(mktemp .env.voice.XXXXXXXX)
  sed -E '/^LIVEKIT_(URL|KEY|SECRET)=/d' .env >"$tmp"
  printf '\n' >>"$tmp"
  cat "$base/tako.env" >>"$tmp"
  mv "$tmp" .env
  if ! apply; then
    cat "$backup" >.env
    apply || stop 'Verifique a API após restauração do .env'
    stop 'Falha na ativação; .env restaurado'
  fi
  echo ' API ativa. Teste uma chamada no app.'
  exit
fi
[[ ${1:-} == install ]] || stop 'Use install ou tako'
[[ $(getent ahostsv4 "$host" | awk '{print $1}' | sort -u) == "$ip" ]] || stop 'DNS divergente'
[[ ! -e $site && ! -L $site && ! -e $link && ! -L $link ]] || stop 'Site já existe; não sobrescrevi'
nginx -t
conf=$(nginx -T 2>/dev/null)
[[ $conf != *"$host"* ]] || stop 'Domínio já configurado no nginx'
unset conf
[[ -z $(ss -Hlnut 'sport = :7880 or sport = :7881 or sport = :7882') ]] || stop 'Portas ocupadas'
awk '/MemAvailable:/{exit ($2<1572864)}' /proc/meminfo || stop 'Pouca memória disponível'
install -d -m700 "$base"
install -d -m755 "$web"
cd "$base"
for file in compose.yaml livekit.yaml tako.env; do [[ ! -e $file && ! -L $file ]] || stop "Já existe $file"; done
cat >compose.yaml <<'YAML'
name: lagos-voice
services:
  voice:
    image: livekit/livekit-server:v1.14.1
    command: ["--config", "/etc/livekit.yaml"]
    restart: unless-stopped
    mem_limit: 512m
    cpus: 1.0
    volumes:
      - ./livekit.yaml:/etc/livekit.yaml:ro
    ports:
      - "127.0.0.1:7880:7880/tcp"
      - "45.190.208.40:7881:7881/tcp"
      - "45.190.208.40:7882:7882/udp"
    logging:
      options: {max-size: "5m", max-file: "2"}
YAML
docker compose pull voice
key=API$(openssl rand -hex 10)
secret=$(openssl rand -hex 32)
cat >livekit.yaml <<EOF
port: 7880
rtc:
  tcp_port: 7881
  udp_port: 7882
  use_external_ip: true
keys:
  $key: "$secret"
EOF
printf 'LIVEKIT_URL=wss://%s\nLIVEKIT_KEY=%s\nLIVEKIT_SECRET=%s\n' "$host" "$key" "$secret" >tako.env
unset key secret
rollback(){
  trap - ERR
  set +e
  if [[ $(readlink "$link") == "$site" ]]; then unlink "$link"; nginx -t && systemctl reload nginx; fi
  docker compose stop voice
  echo 'Instalação interrompida; arquivos preservados para diagnóstico.' >&2
  exit 1
}
trap rollback ERR
docker compose up -d voice
curl -fsS --max-time 3 --retry 20 --retry-all-errors --retry-delay 1 http://127.0.0.1:7880/ >/dev/null
cat >"$site" <<'NGINX'
server {
  listen 80;
  server_name voz.lagoshost.com.br;
  access_log off;
  location ^~ /.well-known/acme-challenge/ { root /var/www/lagoshost-voice-acme; }
  location / { return 301 https://voz.lagoshost.com.br$request_uri; }
}
NGINX
ln -s "$site" "$link"
nginx -t
systemctl reload nginx
certbot certonly --non-interactive --webroot -w "$web" -d "$host" --keep-until-expiring --deploy-hook 'nginx -t && systemctl reload nginx'
test -s "$cert/fullchain.pem"
cat >>"$site" <<'NGINX'
server {
  listen 443 ssl;
  server_name voz.lagoshost.com.br;
  ssl_certificate /etc/letsencrypt/live/voz.lagoshost.com.br/fullchain.pem;
  ssl_certificate_key /etc/letsencrypt/live/voz.lagoshost.com.br/privkey.pem;
  access_log off;
  error_log /var/log/nginx/lagos-voice-error.log crit;
  location / {
    proxy_pass http://127.0.0.1:7880;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_set_header X-Forwarded-Proto https;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_read_timeout 3600s;
    proxy_send_timeout 3600s;
    proxy_buffering off;
  }
}
NGINX
nginx -t
systemctl reload nginx
curl -fsS --retry 5 --retry-all-errors --retry-delay 1 --max-time 5 --resolve "$host:443:127.0.0.1" "https://$host/" >/dev/null
ufw allow proto udp to "$ip" port 7882 comment 'Lagos Voice RTC'
trap - ERR
echo 'Lagos Voice: HTTPS local OK. Teste a mídia com dois aparelhos.'
