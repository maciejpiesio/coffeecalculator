#!/usr/bin/env bash
# Builds the web app and the product page (landing/) and deploys both to the Hostinger VPS.
# Usage: scripts/deploy.sh            (SSH host alias "hostinger" from ~/.ssh/config)
#        HOST=other scripts/deploy.sh
set -euo pipefail

HOST="${HOST:-hostinger}"
DOMAIN="${DOMAIN:-coffee.piesio.cloud}"  # the app. DNS: A coffee → 179.67.213.209 in the Hostinger zone of piesio.cloud
SITE_DOMAIN="dial.piesio.cloud"          # the product page; also named in deploy/Caddyfile. DNS: A dial → same VPS
REMOTE_DIR="coffee"                                         # relative to the remote $HOME
NOD_DIR="nod/nod-server-linux-amd64"                         # nod stack that owns ports 80/443
NOD_CADDY="nod-edba2bb04f34bacb-https-1"

root="$(cd "$(dirname "$0")/.." && pwd)"

echo "1/4 build"
(cd "$root/web" && npm ci --silent && npm test --silent && npm run check --silent && BASE_PATH='' npm run build --silent)
node "$root/scripts/landing-check.mjs"

echo "2/4 upload"
ssh "$HOST" "mkdir -p $REMOTE_DIR/site $REMOTE_DIR/landing $REMOTE_DIR/next"
# Config goes to next/ first: the server validates it before it replaces the live one.
rsync -az "$root/deploy/compose.yaml" "$root/deploy/Caddyfile" "$HOST:$REMOTE_DIR/next/"
rsync -az --delete --delay-updates "$root/web/build/" "$HOST:$REMOTE_DIR/site/"
rsync -az --delete --delay-updates "$root/landing/" "$HOST:$REMOTE_DIR/landing/"

echo "3/4 server"
# ssh joins its arguments into one remote command line: quote the value that contains a space.
ssh "$HOST" "DOMAINS='$DOMAIN $SITE_DOMAIN'" REMOTE_DIR="$REMOTE_DIR" NOD_DIR="$NOD_DIR" NOD_CADDY="$NOD_CADDY" bash -s <<'REMOTE'
set -euo pipefail
cd "$HOME/$REMOTE_DIR"
# Our container: Caddy runs with "admin off", so a changed Caddyfile or compose file needs a recreate.
# Content changes (site/, landing/) need nothing: the container mounts them read-only.
if ! cmp -s next/Caddyfile Caddyfile || ! cmp -s next/compose.yaml compose.yaml; then
  docker run --rm -v "$PWD/next/Caddyfile:/etc/caddy/Caddyfile:ro" caddy:2-alpine \
    caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null \
    || { echo "new coffee Caddyfile is invalid; live config kept" >&2; exit 1; }
  cp Caddyfile Caddyfile.prev && cp compose.yaml compose.yaml.prev
  cp next/Caddyfile Caddyfile && cp next/compose.yaml compose.yaml
  if ! docker compose up -d --quiet-pull --force-recreate; then
    # Put the old config back and bring the old container up again; the next run sees a change and retries.
    cp Caddyfile.prev Caddyfile && cp compose.yaml.prev compose.yaml
    docker compose up -d --quiet-pull --force-recreate || true
    echo "coffee container failed on the new config; previous config restored" >&2; exit 1
  fi
  echo "coffee container recreated on the new config"
else
  docker compose up -d --quiet-pull
fi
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
# A nod update may overwrite its Caddyfile: re-add our site blocks if missing, all in one backup/validate/reload.
missing=""
for d in $DOMAINS; do grep -q "^$d {" "$f" || missing="$missing $d"; done
if [ -n "$missing" ]; then
  cp "$f" "$f.bak-coffee"
  # Append in place: the file is bind-mounted, so its inode must not change.
  for d in $missing; do printf '\n%s {\n\treverse_proxy coffee:80\n}\n' "$d" >> "$f"; done
  if ! docker exec "$NOD_CADDY" caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null 2>&1 \
     || ! docker exec "$NOD_CADDY" caddy reload --config /etc/caddy/Caddyfile --adapter caddyfile; then
    cat "$f.bak-coffee" > "$f"   # restore in place, nod keeps its working config
    echo "nod Caddy rejected the config, restored backup" >&2
    exit 1
  fi
  echo "added$missing to nod Caddy"
fi
REMOTE

echo "4/4 check"
# want URL STATUS [TEXT]: retries while the first deploy waits for Let's Encrypt.
want() {
  local body code
  for _ in $(seq 1 30); do
    body=$(curl -s --connect-timeout 5 --max-time 15 -w '\n%{http_code}' "$1" || true); code="${body##*$'\n'}"
    if [ "$code" = "$2" ] && { [ -z "${3:-}" ] || grep -q "$3" <<<"$body"; }; then echo "ok $2 $1"; return 0; fi
    sleep 2
  done
  echo "FAIL $1: wanted $2${3:+ with \"$3\"}, last HTTP $code" >&2; return 1
}
fail=0
want "https://$DOMAIN/" 200 '<div' || fail=1
want "https://$DOMAIN/recipe?id=v60-hoffmann-ultimate" 200 || fail=1
want "https://$DOMAIN/sw.js" 200 || fail=1
want "https://$SITE_DOMAIN/" 200 'name="dial-site"' || fail=1
want "https://$SITE_DOMAIN/assets/og.png" 200 || fail=1
want "https://$SITE_DOMAIN/missing.png" 404 || fail=1
if curl -s --connect-timeout 5 --max-time 15 "https://$DOMAIN/" | grep -q 'name="dial-site"'; then echo "FAIL $DOMAIN serves the product page" >&2; fail=1; fi
[ "$fail" = 0 ] && echo "live: https://$DOMAIN/ and https://$SITE_DOMAIN/"
exit "$fail"
