#!/bin/sh
set -eu

project_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)

(
  cd "$project_root/frontend"
  npm ci
  npm run lint
  VITE_API_URL= npm run build
)

(
  cd "$project_root/backend"
  ./mvnw clean package
)

python3 "$project_root/scripts/package_release.py"
