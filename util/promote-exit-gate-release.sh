#!/bin/bash

# Generates the OSS Exit Gate publishing manifest for a Dagger release version
# and uploads it to GCS to trigger Maven Central promotion.
#
# Usage:
#   util/promote-exit-gate-release.sh "2.62" "manifest-2.62-12345-1.json"

set -euo pipefail

readonly MANIFEST_NAME_REGEX='^[A-Za-z0-9][A-Za-z0-9._-]*\.json$'
readonly EXIT_GATE_BUCKET="gs://oss-exit-gate-prod-projects-bucket"
readonly MANIFEST_DIR="${EXIT_GATE_BUCKET}/dagger/mavencentral/manifests"

TEMP_DIR=""

main() {
  if (( $# != 2 )) || [[ -z "$1" ]] || [[ -z "$2" ]]; then
    echo "Usage: $0 <version> <manifest-name>" >&2
    exit 1
  fi
  local version="$1"
  local manifest_name="$2"

  "$(dirname "$0")/validate-dagger-version.sh" "${version}"
  if [[ ! "${manifest_name}" =~ ${MANIFEST_NAME_REGEX} ]]; then
    echo "Invalid manifest name: '${manifest_name}'" >&2
    exit 1
  fi

  trap cleanup EXIT
  umask 077
  local temp_root="${RUNNER_TEMP:-${TMPDIR:-/tmp}}"
  TEMP_DIR="$(mktemp -d "${temp_root%/}/exit-gate-manifest.XXXXXX")"

  local manifest_path="${TEMP_DIR}/${manifest_name}"
  python3 "$(dirname "$0")/generate-exit-gate-manifest.py" \
    "${version}" \
    "${manifest_path}"
  gcloud storage cp \
    "${manifest_path}" \
    "${MANIFEST_DIR}/${manifest_name}"
}

cleanup() {
  if [[ -n "${TEMP_DIR}" ]]; then
    rm -rf "${TEMP_DIR}"
  fi
}

main "$@"
