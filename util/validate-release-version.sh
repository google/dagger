#!/bin/bash

# Validates a candidate Dagger release version against the latest published
# GitHub release and verifies that its git tag does not already exist on origin.
#
# Usage:
#   util/validate-release-version.sh "2.62"
#   util/validate-release-version.sh "2.61.1"

set -euo pipefail

# Fails if the target git tag already exists on origin or remote tags cannot be
# queried.
verify_remote_tag_absent() {
  local tag="$1"
  local tag_rc=0

  git ls-remote --exit-code --tags origin "refs/tags/${tag}" >/dev/null \
    || tag_rc=$?
  if (( tag_rc == 0 )); then
    echo "Git tag '${tag}' already exists on origin." >&2
    return 1
  elif (( tag_rc != 2 )); then
    echo "Failed to query remote tags on origin (exit ${tag_rc})." >&2
    return "${tag_rc}"
  fi
}

main() {
  if (( $# != 1 )); then
    echo "Usage: $0 <version>" >&2
    exit 1
  fi
  local version="$1"
  local current
  if ! current="$("$(dirname "$0")/latest-dagger-version.sh")"; then
    echo >&2 "Failed to determine the latest published Dagger release version."
    exit 1
  fi

  "$(dirname "$0")/validate-dagger-version.sh" \
    "${version}" \
    --current-version "${current}"
  verify_remote_tag_absent "dagger-${version}"

  echo "Validated release version: ${version} (last release was ${current})"
}

main "$@"
