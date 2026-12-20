#!/usr/bin/env bash
# Загружает подписанный APK в закрытый бакет Supabase Storage `apk`
# и регистрирует релиз в таблице `releases`.
# Нужные переменные: SUPABASE_URL, SUPABASE_SECRET_KEY, CHANNEL, VERSION_CODE, VERSION_NAME.
# Необязательная: CHANGELOG.
set -euo pipefail

APK="${1:?usage: publish_release.sh <path-to-apk>}"
: "${SUPABASE_URL:?SUPABASE_URL is required}"
: "${SUPABASE_SECRET_KEY:?SUPABASE_SECRET_KEY is required}"
: "${CHANNEL:?CHANNEL is required}"
: "${VERSION_CODE:?VERSION_CODE is required}"
: "${VERSION_NAME:?VERSION_NAME is required}"
CHANGELOG="${CHANGELOG:-}"

FILE="app-${CHANNEL}-${VERSION_NAME}.apk"
OBJECT="${CHANNEL}/${VERSION_CODE}/${FILE}"
SHA256="$(sha256sum "$APK" | cut -d' ' -f1)"
SIZE="$(stat -c%s "$APK")"

# Новые ключи sb_secret_* передаются только в apikey; старые JWT-ключи ещё и в Authorization.
auth=(-H "apikey: ${SUPABASE_SECRET_KEY}")
case "$SUPABASE_SECRET_KEY" in
  eyJ*) auth+=(-H "Authorization: Bearer ${SUPABASE_SECRET_KEY}") ;;
esac

echo "Uploading ${OBJECT} (${SIZE} bytes, sha256 ${SHA256})"
curl --fail-with-body -sS -X POST "${auth[@]}" \
  -H "Content-Type: application/vnd.android.package-archive" \
  -H "x-upsert: true" \
  --data-binary @"$APK" \
  "${SUPABASE_URL}/storage/v1/object/apk/${OBJECT}"
echo

BODY="$(jq -n \
  --arg channel "$CHANNEL" \
  --arg version_name "$VERSION_NAME" \
  --argjson version_code "$VERSION_CODE" \
  --arg apk_path "$OBJECT" \
  --arg sha256 "$SHA256" \
  --argjson size_bytes "$SIZE" \
  --arg changelog "$CHANGELOG" \
  '{channel: $channel, version_name: $version_name, version_code: $version_code,
    apk_path: $apk_path, sha256: $sha256, size_bytes: $size_bytes,
    changelog: (if $changelog == "" then null else $changelog end)}')"

echo "Registering release ${CHANNEL} ${VERSION_NAME} (${VERSION_CODE})"
curl --fail-with-body -sS -X POST "${auth[@]}" \
  -H "Content-Type: application/json" \
  -H "Prefer: resolution=merge-duplicates,return=minimal" \
  -d "$BODY" \
  "${SUPABASE_URL}/rest/v1/releases?on_conflict=channel,version_code"
echo "Done."
