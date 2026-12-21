#!/bin/bash
# TODO(bcorso): Consider sharing this script with utils/generate-latest-docs.sh

set -euo pipefail

if [ $# -lt 1 ]; then
  echo "usage $0 <version-name>"
  exit 1;
fi
readonly VERSION_NAME=$1
shift 1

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
  git push origin gh-pages
fi
cd ..
rm -rf gh-pages
