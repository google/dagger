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

readonly SCRIPT="$1"

main() {
  test_accepts_valid_versions
  test_rejects_invalid_versions
  test_accepts_valid_next_versions
  test_rejects_non_next_versions
  test_rejects_invalid_current_version
  test_rejects_invalid_next_version
  test_rejects_invalid_arguments
}

test_accepts_valid_versions() {
  assert_accepts "2.61"
  assert_accepts "2.61.1"
  assert_accepts "2.0"
  assert_accepts "2.0.1"
  assert_accepts "2.10.10"
  assert_accepts "2.100.25"
}

test_rejects_invalid_versions() {
  assert_rejects 2 "Invalid Dagger release" ""
  assert_rejects 2 "Invalid Dagger release" "1.0"
  assert_rejects 2 "Invalid Dagger release" "-flag"
  assert_rejects 2 "Invalid Dagger release" "--"
  assert_rejects 2 "Invalid Dagger release" "v2.61"
  assert_rejects 2 "Invalid Dagger release" "2.*"
  assert_rejects 2 "Invalid Dagger release" " 2.61"
  assert_rejects 2 "Invalid Dagger release" "2.61 "
  assert_rejects 2 "Invalid Dagger release" "2.61 2.62"
  assert_rejects 2 "Invalid Dagger release" $'2.61\n'
  assert_rejects 2 "Invalid Dagger release" $'2.61\n2.62'
  assert_rejects 2 "Invalid Dagger release" $'2.61\r'
  assert_rejects 2 "Invalid Dagger release" $'2.61\t'
  assert_rejects 2 "Invalid Dagger release" "2."
  assert_rejects 2 "Invalid Dagger release" "2.61."
  assert_rejects 2 "Invalid Dagger release" "2.00"
  assert_rejects 2 "Invalid Dagger release" "2.01"
  assert_rejects 2 "Invalid Dagger release" "2.0.0"
  assert_rejects 2 "Invalid Dagger release" "2.61.0"
  assert_rejects 2 "Invalid Dagger release" "2.61.00"
  assert_rejects 2 "Invalid Dagger release" "2.61.01"
  assert_rejects 2 "Invalid Dagger release" "2.61.1.1"
  assert_rejects 2 "Invalid Dagger release" "2.61/../x"
}

test_accepts_valid_next_versions() {
  assert_accepts "2.62" --current-version "2.61"
  assert_accepts "2.62" --current-version "2.61.2"
  assert_accepts "2.61.1" --current-version "2.61"
  assert_accepts "2.61.3" --current-version "2.61.2"
  assert_accepts "2.1" --current-version "2.0"
  assert_accepts "2.0.1" --current-version "2.0"
  assert_accepts "2.10" --current-version "2.9"
  assert_accepts "2.9.10" --current-version "2.9.9"
  assert_accepts "2.10" --current-version "2.9.9"
  assert_accepts "2.10.11" --current-version "2.10.10"
}

test_rejects_non_next_versions() {
  assert_rejects 1 "'2.62' or '2.61.1'" "2.61" --current-version "2.61"
  assert_rejects 1 "'2.62' or '2.61.2'" "2.61.1" --current-version "2.61.1"
  assert_rejects 1 "'2.62' or '2.61.1'" "2.60" --current-version "2.61"
  assert_rejects 1 "'2.62' or '2.61.3'" "2.61.1" --current-version "2.61.2"
  assert_rejects 1 "'2.62' or '2.61.2'" "2.61" --current-version "2.61.1"
  assert_rejects 1 "'2.63' or '2.62.1'" "2.61.1" --current-version "2.62"
  assert_rejects 1 "'2.62' or '2.61.1'" "2.63" --current-version "2.61"
  assert_rejects 1 "'2.62' or '2.61.1'" "2.61.2" --current-version "2.61"
  assert_rejects 1 "'2.62' or '2.61.3'" "2.61.4" --current-version "2.61.2"
  assert_rejects 1 "'2.62' or '2.61.1'" "2.62.1" --current-version "2.61"
  assert_rejects 1 "'2.62' or '2.61.3'" "2.62.1" --current-version "2.61.2"
  assert_rejects 1 "'2.1' or '2.0.1'" "2.1.1" --current-version "2.0"
}

test_rejects_invalid_current_version() {
  assert_rejects 2 "Invalid current Dagger" "2.62" --current-version ""
  assert_rejects 2 "Invalid current Dagger" "2.62" --current-version "invalid"
  assert_rejects 2 "Invalid current Dagger" "2.62" --current-version "2.61.0"
}

test_rejects_invalid_next_version() {
  assert_rejects 2 "Invalid Dagger release" "" --current-version "2.61"
  assert_rejects 2 "Invalid Dagger release" "invalid" --current-version "2.61"
  assert_rejects 2 "Invalid Dagger release" "2.61.0" --current-version "2.61"
}

test_rejects_invalid_arguments() {
  assert_rejects 1 "Usage:"
  assert_rejects 1 "Usage:" "2.61" "extra"
  assert_rejects 1 "Usage:" "2.62" --current-version
  assert_rejects 1 "Usage:" "2.62" --current-version=2.61
  assert_rejects 1 "Usage:" "2.62" --unknown "2.61"
  assert_rejects 1 "Usage:" --current-version "2.61" "2.62"
  assert_rejects 1 "Usage:" "2.62" --current-version "2.61" "extra"
}

assert_accepts() {
  if ! "${SCRIPT}" "$@"; then
    echo "FAIL: expected script to accept arguments: $*" >&2
    exit 1
  fi
}

assert_rejects() {
  local expected_rc="$1"
  local expected_err="$2"
  shift 2
  local err rc=0

  err="$("${SCRIPT}" "$@" 2>&1 >/dev/null)" || rc=$?
  if (( rc != expected_rc )); then
    echo >&2 \
      "FAIL: expected exit ${expected_rc}, got ${rc} for args: $*"
    exit 1
  fi
  if [[ "${err}" != *"${expected_err}"* ]]; then
    echo >&2 \
      "FAIL: expected stderr containing '${expected_err}', got: ${err}"
    exit 1
  fi
}

main "$@"
