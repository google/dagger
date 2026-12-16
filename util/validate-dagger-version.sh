#!/bin/bash

# Validates Dagger release version format ("2.X" or "2.X.Y"). When
# --current-version is provided, also validates that the version is the next
# major ("2.(X+1)") or minor ("2.X.(Y+1)") release after it.
#
# Usage:
#   util/validate-dagger-version.sh "2.62"
#   util/validate-dagger-version.sh "2.62" --current-version "2.61"
#   util/validate-dagger-version.sh "2.61.1" --current-version "2.61"

set -euo pipefail

readonly VERSION_REGEX='^2\.(0|[1-9][0-9]*)(\.[1-9][0-9]*)?$'

# Enforces strict Dagger release version format (e.g. "2.61" or "2.61.1"). This
# prevents typos and stops malformed inputs from acting as CLI flags (leading
# '-') or path segments ('/', '..') in downstream release scripts.
validate_version_format() {
  local version="$1"
  local label="${2:-Dagger release version}"

  if [[ ! "${version}" =~ ${VERSION_REGEX} ]]; then
    echo >&2 \
      "Invalid ${label} '${version}':" \
      "expected '2.<major>' or '2.<major>.<minor>'."
    return 2
  fi
}

# Checks that next_version equals either the next major or minor bump after
# current_version. Assumes both versions already passed format validation.
validate_next_version() {
  local next_version="$1"
  local current_version="$2"
  local major minor next_major next_minor

  major="$(echo "${current_version}" | cut -d. -f2)"
  minor="$(echo "${current_version}" | cut -d. -f3)"
  next_major="2.$((major + 1))"
  next_minor="2.${major}.$((${minor:-0} + 1))"

  if [[ "${next_version}" != "${next_major}" &&
        "${next_version}" != "${next_minor}" ]]; then
    echo >&2 \
      "Invalid next Dagger release version '${next_version}':" \
      "expected '${next_major}' or '${next_minor}'" \
      "after '${current_version}'."
    return 1
  fi
}

main() {
  if (( $# == 1 )); then
    validate_version_format "$1"
  elif (( $# == 3 )) && [[ "$2" == "--current-version" ]]; then
    validate_version_format "$1"
    validate_version_format "$3" "current Dagger release version"
    validate_next_version "$1" "$3"
  else
    echo >&2 \
      "Usage: $0 <version-name> [--current-version <current-version>]"
    exit 1
  fi
}

main "$@"
