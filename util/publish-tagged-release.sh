#!/bin/bash

set -euo pipefail

# Returns 0 if the tag exists on origin, returns 1 if absent, and exits on
# unexpected git errors.
remote_tag_exists() {
  local tag="$1"
  local tag_rc=0

  git ls-remote --exit-code --tags origin "refs/tags/${tag}" >/dev/null || tag_rc=$?
  if (( tag_rc == 0 )); then
    return 0
  elif (( tag_rc == 2 )); then
    return 1
  else
    echo "Failed to query remote tags on origin (exit ${tag_rc})." >&2
    exit "${tag_rc}"
  fi
}

# Stamps the release version into build_defs.bzl, commits and tags the release
# locally, and pushes the tag to GitHub.
publish_release_tag() {
  local version="$1"
  local tag="$2"

  # Set the version string that is used as a tag in all of our libraries. If
  # another repo depends on a versioned tag of Dagger, their java_library.tags
  # should match the versioned release.
  sed -i s/'${project.version}'/"${version}"/g build_defs.bzl

  # Note: We avoid committing until after deploying in case deploying fails and
  # we need to run the script again.
  git commit -m "${version} release" build_defs.bzl
  git tag -a -m "Dagger ${version}" "${tag}"

  # Authenticate with GH_TOKEN when available (needed when actions/checkout runs
  # with persist-credentials: false).
  if [[ -n "${GH_TOKEN:-}" ]]; then
    git push "https://x-access-token:${GH_TOKEN}@github.com/google/dagger" tag "${tag}"
  else
    git push origin tag "${tag}"
  fi
}

main() {
  if (( $# < 1 )); then
    echo "Usage: $0 <version-name>" >&2
    exit 1
  fi
  local version="$1"
  local tag="dagger-${version}"

  "$(dirname "$0")/validate-dagger-version.sh" "${version}"

  # Skip if the release tag was already pushed (e.g., when retrying the
  # post-publish job after a transient docs failure).
  if remote_tag_exists "${tag}"; then
    echo "Tag ${tag} already exists on origin; skipping tag push."
    return 0
  fi

  publish_release_tag "${version}" "${tag}"
}

main "$@"
