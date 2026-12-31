#!/usr/bin/env bash
# Bash equivalent of init-env.ps1 for Linux/macOS.
set -euo pipefail

force=0
for arg in "$@"; do
  case "$arg" in
    --force|-Force) force=1 ;;
    *) echo "Unknown argument: $arg (use --force to replace .env)" >&2; exit 2 ;;
  esac
done

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
template="$repo_root/.env.example"
destination="$repo_root/.env"

if [[ -f "$destination" && "$force" -ne 1 ]]; then
  echo ".env already exists. Use --force only when you intentionally want to replace it." >&2
  exit 1
fi

if command -v openssl >/dev/null 2>&1; then
  jwt_secret="$(openssl rand -base64 48 | tr -d '\n')"
else
  jwt_secret="$(head -c 48 /dev/urandom | base64 | tr -d '\n')"
fi

tmp="$(mktemp)"
trap 'rm -f "$tmp"' EXIT
# Replace only the JWT_SECRET line; keep every other template value untouched.
awk -v secret="$jwt_secret" '/^JWT_SECRET=/{print "JWT_SECRET=" secret; next} {print}' "$template" > "$tmp"
mv "$tmp" "$destination"
trap - EXIT
chmod 600 "$destination" 2>/dev/null || true
echo "Created $destination with a unique signing key."
