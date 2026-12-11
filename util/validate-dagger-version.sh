#!/bin/bash

set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 <version-name>" >&2
  exit 1
fi
readonly VERSION_NAME="$1"

# Enforce strict Dagger release version format (e.g. "2.61" or "2.61.1"). This
# prevents typos and stops malformed inputs from acting as CLI flags (leading
# '-') or path segments ('/', '..') in downstream release scripts.
if [[ ! "${VERSION_NAME}" =~ ^2\.(0|[1-9][0-9]*)(\.[1-9][0-9]*)?$ ]]; then
  echo "Invalid Dagger release version '${VERSION_NAME}': expected '2.<major>' or '2.<major>.<minor>'." >&2
  exit 2
fi
