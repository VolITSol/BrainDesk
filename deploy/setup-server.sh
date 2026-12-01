#!/usr/bin/env bash
# Einmalig auf dem Server als root ausführen: Docker installieren, Repo holen, Secrets erzeugen, starten.
set -euo pipefail
command -v docker >/dev/null || curl -fsSL https://get.docker.com | sh
command -v git >/dev/null || (apt-get update && apt-get install -y git)
[ -d /opt/braindesk ] || git clone https://github.com/VolITSol/BrainDesk.git /opt/braindesk
cd /opt/braindesk && git pull --ff-only
if [ ! -f deploy/.env ]; then
  WEBPW=$(openssl rand -base64 18)
  HASH=$(docker run --rm caddy:2-alpine caddy hash-password --plaintext "$WEBPW")
  cat > deploy/.env <<ENV
BRAINDESK_HOST=${BRAINDESK_HOST:-v2202611465877565906.nicesrv.de}
DB_PASSWORD=$(openssl rand -hex 24)
BASIC_AUTH_USER=braindesk
BASIC_AUTH_HASH='$HASH'
BRAINDESK_AI_PROVIDER=openai
OPENAI_API_KEY=
ANTHROPIC_API_KEY=
ENV
  chmod 600 deploy/.env
  echo ">>> Web-Login: braindesk / $WEBPW   (jetzt notieren – wird nicht gespeichert)"
fi
docker compose -f deploy/docker-compose.prod.yml --env-file deploy/.env up -d --build
docker compose -f deploy/docker-compose.prod.yml --env-file deploy/.env ps
