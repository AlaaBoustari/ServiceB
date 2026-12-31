#!/usr/bin/env bash
set -euo pipefail
umask 077

if [[ $# -ne 1 || ! ${1:-} =~ ^sha256:[0-9a-f]{64}$ ]]; then
    echo 'Usage: cartati-deploy-b sha256:<64 lowercase hex characters>' >&2
    exit 2
fi

image="ghcr.io/alaaboustari/serviceb/switch@$1"
cd /opt/cartati
unset SWITCH_IMAGE

exec 9>/opt/cartati/deploy.lock
flock -w 120 9

candidate=$(mktemp /opt/cartati/.switch-image.XXXXXX)
trap 'rm -f "$candidate"' EXIT
printf 'SWITCH_IMAGE=%s\n' "$image" > "$candidate"

compose=(docker compose --env-file .env)
"${compose[@]}" --env-file "$candidate" pull switch

if "${compose[@]}" --env-file "$candidate" up -d \
        --no-deps --pull never --wait --wait-timeout 120 switch &&
   mv -f "$candidate" image.env; then
    printf 'Deployed %s\n' "$image"
    exit 0
fi

echo 'Deployment failed. Restoring the previous switch image.' >&2
if "${compose[@]}" --env-file image.env up -d \
        --no-deps --pull never --wait --wait-timeout 120 switch; then
    echo 'Previous switch image restored.' >&2
else
    echo 'Rollback failed. Check the switch container logs on EC2.' >&2
fi
exit 1
