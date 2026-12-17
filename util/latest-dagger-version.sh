#!/bin/bash

set -euo pipefail

function github-rest-api {
  local GITHUB_REST_API=$1
  local GITHUB_API_HEADER_ACCEPT="Accept: application/vnd.github.v3+json"
  # Grab the GH_TOKEN or else default to an empty string.
  local GITHUB_TOKEN="${GH_TOKEN:-}"

  if [ -z "$GITHUB_TOKEN" ]; then
    curl -fsSL "$GITHUB_REST_API" -H "$GITHUB_API_HEADER_ACCEPT"
  else
    curl -fsSL "$GITHUB_REST_API" \
      -H "$GITHUB_API_HEADER_ACCEPT" \
      -H "authorization: Bearer $GITHUB_TOKEN"
  fi
}

function github-latest-release-tag {
  local REPO_NAME=$1

  # Queries the published GitHub Release marked "Latest" (ignores bare git tags,
  # drafts, and pre-releases). Release notes do not affect selection.
  local RELEASE_API="https://api.github.com/repos/$REPO_NAME/releases/latest"

  # This gets the latest release info (as json) from github.
  local RELEASE_JSON
  RELEASE_JSON="$(github-rest-api "$RELEASE_API")" || exit $?

  # Return the latest release tag
  echo "$RELEASE_JSON" | jq -r '.tag_name // empty'
}

function dagger-latest-release {
  # Get the latest Dagger release tag, e.g. "dagger-2.31.2" or "dagger-2.32"
  local DAGGER_RELEASE_TAG
  DAGGER_RELEASE_TAG="$(github-latest-release-tag "google/dagger")" || exit $?

  # Converts the "tag_name" to a version, e.g. "dagger-2.32" => "2.32"
  if [[ "$DAGGER_RELEASE_TAG" != dagger-* ]]; then
    echo >&2 "Unexpected GitHub release tag: '$DAGGER_RELEASE_TAG'"
    exit 1
  fi

  local VERSION="${DAGGER_RELEASE_TAG#dagger-}"
  if [[ -z "$VERSION" ]]; then
    echo >&2 "Empty version in GitHub release tag: '$DAGGER_RELEASE_TAG'"
    exit 1
  fi
  echo "$VERSION"
}

type jq >/dev/null 2>&1 || {
  echo >&2 "jq is not installed.  Try 'sudo apt-get install jq'.";
  exit 1;
}

dagger-latest-release
