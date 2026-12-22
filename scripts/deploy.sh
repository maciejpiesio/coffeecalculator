#!/usr/bin/env bash
# Builds the web app and deploys it to the Hostinger VPS.
# Usage: scripts/deploy.sh            (SSH host alias "hostinger" from ~/.ssh/config)
#        HOST=other scripts/deploy.sh
set -euo pipefail

HOST="${HOST:-hostinger}"
DOMAIN="${DOMAIN:-coffee.piesio.cloud}"  # DNS: A coffee → 179.67.213.209 in the Hostinger zone of piesio.cloud
REMOTE_DIR="coffee"                                         # relative to the remote $HOME
NOD_DIR="nod/nod-server-linux-amd64"                         # nod stack that owns ports 80/443
NOD_CADDY="nod-edba2bb04f34bacb-https-1"

root="$(cd "$(dirname "$0")/.." && pwd)"

echo "1/4 build"
(cd "$root/web" && npm ci --silent && npm test --silent && npm run check --silent && BASE_PATH='' npm run build --silent)

echo "2/4 upload"
ssh "$HOST" "mkdir -p $REMOTE_DIR/site"
rsync -az "$root/deploy/compose.yaml" "$root/deploy/Caddyfile" "$HOST:$REMOTE_DIR/"
rsync -az --delete --delay-updates "$root/web/build/" "$HOST:$REMOTE_DIR/site/"

echo "3/4 server"
ssh "$HOST" DOMAIN="$DOMAIN" REMOTE_DIR="$REMOTE_DIR" NOD_DIR="$NOD_DIR" NOD_CADDY="$NOD_CADDY" bash -s <<'REMOTE'
set -euo pipefail
cd "$HOME/$REMOTE_DIR" && docker compose up -d --quiet-pull
f="$HOME/$NOD_DIR/Caddyfile"
# A tool that replaced the file (new inode) leaves the container on the old one: validate the host file and restart.
if ! docker exec "$NOD_CADDY" cat /etc/caddy/Caddyfile | cmp -s - "$f"; then
  docker cp "$f" "$NOD_CADDY:/tmp/Caddyfile.host"
  if docker exec "$NOD_CADDY" caddy validate --config /tmp/Caddyfile.host --adapter caddyfile >/dev/null 2>&1; then
    docker restart "$NOD_CADDY" >/dev/null && sleep 5 && echo "nod Caddy restarted on the current Caddyfile"
  else
    echo "host Caddyfile is invalid and differs from the running one; not touching nod" >&2; exit 1
  fi
fi
# A nod update may overwrite its Caddyfile: re-add our site block if missing.
if ! grep -q "^$DOMAIN {" "$f"; then
  cp "$f" "$f.bak-coffee"
  # Append in place: the file is bind-mounted, so its inode must not change.
  printf '\n%s {\n\treverse_proxy coffee:80\n}\n' "$DOMAIN" >> "$f"
  if ! docker exec "$NOD_CADDY" caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null 2>&1 \
     || ! docker exec "$NOD_CADDY" caddy reload --config /etc/caddy/Caddyfile --adapter caddyfile; then
    cat "$f.bak-coffee" > "$f"   # restore in place, nod keeps its working config
    echo "nod Caddy rejected the config, restored backup" >&2
    exit 1
  fi
  echo "added $DOMAIN to nod Caddy"
fi
REMOTE

echo "4/4 check"
for i in $(seq 1 30); do
  code=$(curl -s -o /dev/null -w '%{http_code}' "https://$DOMAIN/" || true)
  [ "$code" = 200 ] && { echo "live: https://$DOMAIN/"; exit 0; }
  sleep 2   # first deploy waits for the Let's Encrypt certificate
done
echo "not reachable yet (last HTTP $code): https://$DOMAIN/" >&2
exit 1
