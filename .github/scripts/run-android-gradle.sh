#!/usr/bin/env bash
set -euo pipefail
exec ./android/gradlew --project-dir android --no-daemon --console=plain "$@"
