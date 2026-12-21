#!/bin/bash
# Deletes any incomplete staged Maven package version in the OSS Exit Gate
# Artifact Registry repository before retrying a release for the same version.
#
# Usage:
#   util/cleanup-exit-gate-staging.sh <version>

set -euo pipefail

readonly PROJECT="oss-exit-gate-prod"
readonly LOCATION="us"
readonly REPOSITORY="dagger--mavencentral"

list_staged_packages() {
  gcloud artifacts packages list \
    --project="${PROJECT}" \
    --location="${LOCATION}" \
    --repository="${REPOSITORY}" \
    --format="value(name)"
}

list_package_versions() {
  local pkg_id="$1"
  gcloud artifacts versions list \
    --package="${pkg_id}" \
    --project="${PROJECT}" \
    --location="${LOCATION}" \
    --repository="${REPOSITORY}" \
    --format="value(name.basename())"
}

delete_package_version() {
  local pkg_id="$1"
  local version="$2"
  gcloud artifacts versions delete "${version}" \
    --package="${pkg_id}" \
    --project="${PROJECT}" \
    --location="${LOCATION}" \
    --repository="${REPOSITORY}" \
    --quiet
}

main() {
  if [ $# -ne 1 ] || [ -z "$1" ]; then
    echo "Usage: $0 <version>" >&2
    exit 1
  fi
  local version="$1"

  # List all Maven packages currently present in the staging Artifact Registry.
  local pkgs
  pkgs="$(list_staged_packages)"

  # For each package, delete any leftover staged entry for ${version} from an
  # earlier failed run. Using `versions list` instead of `versions describe`
  # returns exit code 0 when ${version} is absent while still failing loudly on
  # auth or API errors.
  local pkg pkg_id versions
  while IFS= read -r pkg; do
    [[ -z "${pkg}" ]] && continue
    pkg_id="$(basename "${pkg}")"
    versions="$(list_package_versions "${pkg_id}")"
    # Match an exact version line so "2.62" does not match "2.62.1".
    if grep -Fxq -- "${version}" <<< "${versions}"; then
      echo "Deleting incomplete staged ${pkg_id}@${version} before retry..."
      delete_package_version "${pkg_id}" "${version}"
    fi
  done <<< "${pkgs}"
}

main "$@"
