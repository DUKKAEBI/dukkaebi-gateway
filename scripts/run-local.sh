#!/usr/bin/env bash
# Spring Boot does not read .env, so export it first, then run the app.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f .env ]]; then
  set -a
  # shellcheck disable=SC1091
  source .env
  set +a
else
  echo "warning: .env not found (copy .env.example to .env)" >&2
fi
exec ./gradlew bootRun
