#!/bin/bash

set -euo pipefail

if (( $# == 1 )) && [[ -n "$1" ]]; then
  readonly VERSION_NAME="$1"
  readonly DRY_RUN=false
elif (( $# == 2 )) && [[ -n "$1" ]] && [[ "$2" == "--dry-run" ]]; then
  readonly VERSION_NAME="$1"
  readonly DRY_RUN=true
else
  echo "Usage: $0 <version-name> [--dry-run]" >&2
  exit 1
fi

$(dirname $0)/validate-dagger-version.sh "$VERSION_NAME"

# Set the version string that is used as a tag in all of our libraries. If
# another repo depends on a versioned tag of Dagger, their java_library.tags
# should match the versioned release.
sed -i s/'${project.version}'/"${VERSION_NAME}"/g build_defs.bzl

# Note: We avoid commiting until after deploying in case deploying fails and
# we need to run the script again.
git commit -m "${VERSION_NAME} release" build_defs.bzl
git tag -a -m "Dagger ${VERSION_NAME}" dagger-"${VERSION_NAME}"
# With --dry-run, git push still connects to GitHub, authenticates, checks
# remote refs (catching an existing tag collision), and prints the ref update it
# would send without transferring objects or creating the remote tag
# (server-side hooks and tag rulesets do not run on dry run).
if [[ -n "${GH_TOKEN:-}" ]]; then
  readonly REMOTE="https://x-access-token:${GH_TOKEN}@github.com/google/dagger"
else
  readonly REMOTE="origin"
fi
if [[ "${DRY_RUN}" == "true" ]]; then
  git push --dry-run "${REMOTE}" tag "dagger-${VERSION_NAME}"
else
  git push "${REMOTE}" tag "dagger-${VERSION_NAME}"
fi
