#!/bin/sh
set -eu
set -o pipefail
cd /secrets
umask 077

# Publish a complete file without replacing a secret created by another invocation.
create_secret() (
    name=$1 owner=$2 mode=$3
    if [ -f "$name" ]; then exit 0; fi
    temp=$(mktemp .secret.XXXXXX)
    trap 'rm -f "$temp"' EXIT
    head -c 32 /dev/urandom | base64 | tr -d '\n' > "$temp"
    chown "$owner" "$temp"
    chmod "$mode" "$temp"
    ln "$temp" "$name" || test -f "$name"
)

case "${1:-}" in
    --existing-db)
        # The running database already has credentials. Replacing them would break access.
        test -s postgres_password && test -s marketplace_app_password || {
            echo "Missing credentials for the existing PostgreSQL database" >&2
            exit 1
        }
        ;;
    '')
        create_secret postgres_password postgres:postgres 0400
        create_secret marketplace_app_password postgres:10001 0440
        ;;
    *) exit 2 ;;
esac
create_secret marketplace_jwt_secret 10001:10001 0400
