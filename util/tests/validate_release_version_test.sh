#!/bin/bash
# Copyright (C) 2026 The Dagger Authors.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
# http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

set -euo pipefail

readonly RELEASE_SCRIPT="$1"
readonly VERSION_SCRIPT="$2"
readonly GIT_TARBALL="${3:-}"
readonly BIN_DIR="${TEST_TMPDIR}/bin"
readonly ORIGIN_DIR="${TEST_TMPDIR}/origin.git"
readonly REPO_DIR="${TEST_TMPDIR}/repo"
readonly BROKEN_REPO_DIR="${TEST_TMPDIR}/broken_repo"

main() {
  setup_git
  setup_scripts
  setup_repos

  test_accepts_valid_next_version
  test_rejects_existing_remote_tag
  test_fails_on_remote_query_error
  test_fails_when_latest_version_fails
  test_rejects_invalid_next_version
  test_rejects_invalid_arguments
}

test_accepts_valid_next_version() {
  cd "${REPO_DIR}"
  set_latest_version_stub 'echo "2.61"'
  set_remote_tags "dagger-2.61"
  assert_accepts "2.62"
  assert_accepts "2.61.1"
}

test_rejects_existing_remote_tag() {
  cd "${REPO_DIR}"
  set_latest_version_stub 'echo "2.61"'
  set_remote_tags "dagger-2.62"
  assert_rejects "2.62" "Git tag 'dagger-2.62' already exists on origin."
}

test_fails_on_remote_query_error() {
  cd "${BROKEN_REPO_DIR}"
  set_latest_version_stub 'echo "2.61"'
  assert_rejects "2.61.1" "Failed to query remote tags on origin"
}

test_fails_when_latest_version_fails() {
  cd "${REPO_DIR}"
  set_latest_version_stub 'exit 1'
  assert_rejects "2.61.1" \
    "Failed to determine the latest published Dagger release version."
}

test_rejects_invalid_next_version() {
  cd "${REPO_DIR}"
  set_latest_version_stub 'echo "2.61"'
  assert_rejects "2.63" "expected '2.62' or '2.61.1' after '2.61'."
}

test_rejects_invalid_arguments() {
  cd "${REPO_DIR}"
  set_latest_version_stub 'echo "2.61"'
  # Missing required version argument.
  assert_rejects "Usage: "
  # Unexpected extra argument.
  assert_rejects "2.61.1" "extra" "Usage: "
}

# Isolates Git from host config and optionally unpacks a standalone Git
# tarball (arg 3) for hermetic sandboxes; falls back to system git on PATH
# when omitted.
setup_git() {
  export GIT_CONFIG_NOSYSTEM=1
  export GIT_CONFIG_GLOBAL=/dev/null
  if [[ -n "${GIT_TARBALL}" ]]; then
    local git_dir="${TEST_TMPDIR}/git"
    mkdir -p "${git_dir}"
    tar -xzf "${GIT_TARBALL}" -C "${git_dir}"
    export PATH="${git_dir}/bin:${PATH}"
    export GIT_EXEC_PATH="${git_dir}/lib/git-core"
  fi
}

setup_scripts() {
  mkdir -p "${BIN_DIR}"
  cp "${RELEASE_SCRIPT}" "${BIN_DIR}/validate-release-version.sh"
  cp "${VERSION_SCRIPT}" "${BIN_DIR}/validate-dagger-version.sh"
  chmod +x \
    "${BIN_DIR}/validate-release-version.sh" \
    "${BIN_DIR}/validate-dagger-version.sh"
}

# Creates two local Git repos for testing remote tag checks without network
# access:
#   - REPO_DIR: points origin at ORIGIN_DIR, populated per test via
#     set_remote_tags.
#   - BROKEN_REPO_DIR: points origin at a missing path so git ls-remote fails.
setup_repos() {
  # Pass --template= so git init skips host template directories, which may not
  # exist in hermetic test sandboxes.
  git init -q --template= "${REPO_DIR}"
  # Git tags require a commit to point to; pass inline identity because global
  # and system Git configs are disabled in setup_git.
  git -C "${REPO_DIR}" \
    -c user.name="Test" \
    -c user.email="test@example.com" \
    commit --allow-empty -q -m "init"
  git -C "${REPO_DIR}" remote add origin "${ORIGIN_DIR}"
  set_remote_tags

  # Repo with an unreachable origin to test remote query error handling.
  git init -q --template= "${BROKEN_REPO_DIR}"
  git -C "${BROKEN_REPO_DIR}" remote add origin "${TEST_TMPDIR}/missing.git"
}

# Replaces origin with a fresh bare repo containing only the given remote tags
# (pushed directly without creating local tags) so each test declares its own
# remote state.
set_remote_tags() {
  rm -rf "${ORIGIN_DIR}"
  git init --bare -q --template= "${ORIGIN_DIR}"
  local tag
  for tag in "$@"; do
    git -C "${REPO_DIR}" push -q origin "HEAD:refs/tags/${tag}"
  done
}

set_latest_version_stub() {
  local body="$1"
  printf '#!/bin/bash\n%s\n' "${body}" > "${BIN_DIR}/latest-dagger-version.sh"
  chmod +x "${BIN_DIR}/latest-dagger-version.sh"
}

assert_accepts() {
  if ! "${BIN_DIR}/validate-release-version.sh" "$@"; then
    echo >&2 "FAIL: expected script to accept arguments: $*"
    exit 1
  fi
}

# Usage: assert_rejects [script_args...] <expected_msg>
assert_rejects() {
  local args=()
  while (( $# > 1 )); do
    args+=("$1")
    shift
  done
  local expected_msg="$1"

  local err rc=0
  err="$(
    "${BIN_DIR}/validate-release-version.sh" "${args[@]}" 2>&1 >/dev/null
  )" || rc=$?
  if (( rc == 0 )); then
    echo >&2 "FAIL: expected non-zero exit for args: ${args[*]}"
    exit 1
  fi
  if [[ "${err}" != *"${expected_msg}"* ]]; then
    echo >&2 \
      "FAIL: expected stderr containing '${expected_msg}', got: ${err}"
    exit 1
  fi
}

main "$@"
