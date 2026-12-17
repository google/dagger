#!/bin/bash

# Generates the OSS Exit Gate publishing manifest for a Dagger release version
# and uploads it to GCS to trigger Maven Central promotion. Pass --dry-run to
# validate inputs and generate/print the manifest without uploading to GCS.
#
# Usage:
#   util/promote-exit-gate-release.sh "2.62" "manifest-2.62-12345-1.json" [--dry-run]

set -euo pipefail

readonly MANIFEST_NAME_REGEX='^[A-Za-z0-9][A-Za-z0-9._-]*\.json$'
readonly EXIT_GATE_BUCKET="gs://oss-exit-gate-prod-projects-bucket"
readonly MANIFEST_DIR="${EXIT_GATE_BUCKET}/dagger/mavencentral/manifests"

TEMP_DIR=""

main() {
  if (( $# == 2 )) && [[ -n "$1" ]] && [[ -n "$2" ]]; then
    local -r version="$1"
    local -r manifest_name="$2"
    local -r dry_run=false
  elif (( $# == 3 )) && [[ -n "$1" ]] && [[ -n "$2" ]] \
      && [[ "$3" == "--dry-run" ]]; then
    local -r version="$1"
    local -r manifest_name="$2"
    local -r dry_run=true
  else
    echo "Usage: $0 <version> <manifest-name> [--dry-run]" >&2
    exit 1
  fi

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
  # Neither `gcloud storage cp` nor OSS Exit Gate's Maven Central trigger has a
  # dry-run or validate-only mode (any manifest upload triggers production
  # promotion), so print the generated manifest and skip the upload.
  if [[ "${dry_run}" == "true" ]]; then
    echo "Dry run: skipping upload to ${MANIFEST_DIR}/${manifest_name}."
    cat "${manifest_path}"
  else
    gcloud storage cp \
      "${manifest_path}" \
      "${MANIFEST_DIR}/${manifest_name}"
  fi
}

cleanup() {
  if [[ -n "${TEMP_DIR}" ]]; then
    rm -rf "${TEMP_DIR}"
  fi
}

main "$@"
