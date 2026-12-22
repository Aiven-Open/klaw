#!/usr/bin/env bash
# Replaces the placeholder text BASE64_SECRET_KEY and ENCRYPTOR_SECRET_KEY
# in a properties file with freshly generated random keys.
# Usage: ./set-secret-keys.sh [path/to/application.properties]
set -euo pipefail

FILE="${1:-core/src/main/resources/application.properties}"
FILE_2="${1:-cluster-api/src/main/resources/application.properties}"

if [[ ! -f "$FILE" ]]; then
  echo "File not found: $FILE" >&2
  exit 1
fi

BASE64_KEY="$(openssl rand -base64 32)"
ENCRYPTOR_KEY="$(openssl rand -base64 32)"
DEFAULT_SUPERADMIN_PASSWORD="$(openssl rand -base64 32)"

tmp="$(mktemp)"
# '|' is used as the sed delimiter because base64 output can contain '/'
sed -e "s|BASE64_SECRET_KEY|${BASE64_KEY}|g" \
    -e "s|ENCRYPTOR_SECRET_KEY|${ENCRYPTOR_KEY}|g" \
    -e "s|DEFAULT_SUPERADMIN_PASSWORD|${ENCRYPTOR_KEY}|g" \
    "$FILE" > "$tmp"
cat "$tmp" > "$FILE"
rm -f "$tmp"
echo "Replaced DEFAULT_SUPERADMIN_PASSWORD, BASE64_SECRET_KEY and ENCRYPTOR_SECRET_KEY in $FILE"

sed -e "s|BASE64_SECRET_KEY|${BASE64_KEY}|g" \
    "$FILE_2" > "$tmp"
cat "$tmp" > "$FILE_2"
rm -f "$tmp"

echo "Replaced BASE64_SECRET_KEY in $FILE_2"

echo "Operation completed successfully"