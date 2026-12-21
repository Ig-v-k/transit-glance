#!/usr/bin/env bash
# Проверяет, что APK подписан постоянным ключом релиза (ADR 0007): SHA-256 сертификата совпадает
# с ui/android/release-certificate.sha256. Использование: check-apk-certificate.sh <apk>
# apksigner: переменная APKSIGNER или самый новый $ANDROID_HOME/build-tools/*/apksigner.
set -euo pipefail

apk="${1:?укажи путь к APK}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
certificate_file="$root/ui/android/release-certificate.sha256"

expected="$({ grep -v '^[[:space:]]*#' "$certificate_file" || true; } | tr -d ' :\r\n\t' | tr 'A-F' 'a-f')"
if [ -z "$expected" ]; then
  echo "::error::В $certificate_file нет отпечатка: создай ключ (tools/release-signing/New-ReleaseKey.ps1)" >&2
  exit 1
fi

apksigner="${APKSIGNER:-}"
if [ -z "$apksigner" ]; then
  apksigner="$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1 || true)"
fi
if [ -z "$apksigner" ]; then
  echo "::error::apksigner не найден: задай APKSIGNER или ANDROID_HOME" >&2
  exit 1
fi

if ! certificate_details="$("$apksigner" verify --print-certs "$apk" 2>&1)"; then
  echo "::error::Не удалось проверить подпись APK:" >&2
  printf '%s\n' "$certificate_details" >&2
  exit 1
fi

actual="$(printf '%s\n' "$certificate_details" |
  awk 'tolower($0) ~ /certificate sha-256 digest:/ {
    sub(/^.*digest:[[:space:]]*/, "")
    gsub(/[[:space:]\r]/, "")
    print tolower($0)
    exit
  }')"
if [ -z "$actual" ]; then
  echo "::error::Не удалось извлечь SHA-256 сертификата из вывода apksigner:" >&2
  printf '%s\n' "$certificate_details" >&2
  exit 1
fi

if [ "$actual" != "$expected" ]; then
  echo "::error::APK подписан не ключом релиза: $actual, ожидался $expected (docs/RELEASE-SIGNING.md)" >&2
  exit 1
fi
echo "Подпись APK совпадает с ключом релиза: $actual"
