#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:8080}"

require_status() {
  local path="$1"
  local expected="$2"
  local actual
  actual="$(curl --silent --show-error --output /dev/null --write-out '%{http_code}' "$BASE_URL$path")"
  if [[ "$actual" != "$expected" ]]; then
    printf 'FAIL %-32s expected HTTP %s, got %s\n' "$path" "$expected" "$actual" >&2
    exit 1
  fi
  printf 'PASS %-32s HTTP %s\n' "$path" "$actual"
}

require_status "/" 200
require_status "/styles.css" 200
require_status "/app.js" 200
require_status "/favicon.svg" 200
require_status "/api/health" 200
require_status "/api/donor/donations" 401
require_status "/api/receiver/donations" 401
require_status "/api/admin/dashboard" 401

health="$(curl --fail --silent --show-error "$BASE_URL/api/health")"
grep -q '"status":"UP"' <<< "$health"

printf '\nSmoke checks passed. Authenticated workflows require seeded MySQL data and role-specific tokens.\n'
