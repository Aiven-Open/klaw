#!/usr/bin/env bash
# Replaces the placeholder text BASE64_SECRET_KEY and ENCRYPTOR_SECRET_KEY
# in a properties file with freshly generated random keys.
# Use default locations
# Usage: ./set-secret-keys.sh
# Use specific paths
# Usage: ./set-secret-keys.sh [core/path/to/application.properties] [cluster-api/path/to/application.properties]
set -euo pipefail

FILE="${1:-core/src/main/resources/application.properties}"
FILE_2="${2:-cluster-api/src/main/resources/application.properties}"

if [[ ! -f "$FILE" ]]; then
  echo "File not found: $FILE" >&2
  exit 1
fi

if [[ ! -f "$FILE_2" ]]; then
  echo "File not found: $FILE_2" >&2
  exit 1
fi

BASE64_KEY="$(openssl rand -base64 32)"
KLAW_APP_2_APP_BASE64_KEY="$(openssl rand -base64 32)"
ENCRYPTOR_KEY="$(openssl rand -base64 32)"
DEFAULT_SUPERADMIN_PASSWORD="$(openssl rand -base64 32)"

tmp="$(mktemp)"
# '|' is used as the sed delimiter because base64 output can contain '/'
sed -e "s|klaw.clusterapi.access.base64.secret=|klaw.clusterapi.access.base64.secret=${BASE64_KEY}|g" \
    -e "s|klaw.core.app2app.base64.secret=|klaw.core.app2app.base64.secret=${KLAW_APP_2_APP_BASE64_KEY}|g" \
    -e "s|klaw.jasypt.encryptor.secretkey=|klaw.jasypt.encryptor.secretkey=${ENCRYPTOR_KEY}|g" \
    -e "s|klaw.superadmin.default.password=|klaw.superadmin.default.password=${DEFAULT_SUPERADMIN_PASSWORD}|g" \
    "$FILE" > "$tmp"
cat "$tmp" > "$FILE"
rm -f "$tmp"
echo "Replaced klaw.superadmin.default.password, klaw.core.app2app.base64.secret and ENCRYPTOR_SECRET_KEY in $FILE"

sed -e "s|klaw.clusterapi.access.base64.secret=|klaw.clusterapi.access.base64.secret=${BASE64_KEY}|g" \
    "$FILE_2" > "$tmp"
cat "$tmp" > "$FILE_2"
rm -f "$tmp"

echo "Replaced klaw.clusterapi.access.base64.secret in $FILE_2"

echo "Operation completed successfully"