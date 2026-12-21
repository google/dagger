#!/bin/bash
# TODO(bcorso): Consider sharing this script with utils/generate-latest-docs.sh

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

# Publish javadocs to gh-pages
bazel build //:user-docs.jar

# If a token exists, then use the token to clone the repo. This allows our
# automated workflows to commit without manually authenticating.
if [[ -n "${GH_TOKEN:-}" ]]; then
  git clone --quiet --branch=gh-pages https://x-access-token:${GH_TOKEN}@github.com/google/dagger gh-pages > /dev/null
else
  git clone --quiet --branch=gh-pages https://github.com/google/dagger gh-pages > /dev/null
fi

cd gh-pages
# Remove any existing docs for this version so rerunning after a failed release
# replaces stale files cleanly instead of failing or prompting on unzip.
rm -rf api/$VERSION_NAME
unzip ../bazel-bin/user-docs.jar -d api/$VERSION_NAME
rm -rf api/$VERSION_NAME/META-INF/
# Stage deletions as well as additions, and skip committing if a rerun produces
# identical docs so `git commit` does not fail on an empty commit.
git add -A api/$VERSION_NAME
if ! git diff --cached --quiet; then
  git commit -m "$VERSION_NAME docs"
  # With --dry-run, git push still connects to GitHub, authenticates, checks
  # remote refs (catching non-fast-forward updates), and prints the ref update
  # it would send without transferring objects or modifying the remote branch
  # (server-side hooks and branch rulesets do not run on dry run).
  if [[ "${DRY_RUN}" == "true" ]]; then
    git push --dry-run origin gh-pages
  else
    git push origin gh-pages
  fi
fi
cd ..
rm -rf gh-pages
