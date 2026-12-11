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
  assert_accepts "2.61"
  assert_accepts "2.61.1"
  assert_accepts "2.0"
  assert_accepts "2.0.1"
  assert_accepts "2.10.10"
  assert_accepts "2.100.25"

  assert_rejects
  assert_rejects ""
  assert_rejects "1.0"
  assert_rejects "-flag"
  assert_rejects "v2.61"
  assert_rejects "2.61 2.62"
  assert_rejects "2."
  assert_rejects "2.61."
  assert_rejects "2.00"
  assert_rejects "2.01"
  assert_rejects "2.0.0"
  assert_rejects "2.61.0"
  assert_rejects "2.61.00"
  assert_rejects "2.61.01"
  assert_rejects "2.61.1.1"
  assert_rejects "2.61/../x"
  assert_rejects "2.61" "extra"
}

assert_accepts() {
  if ! "${SCRIPT}" "$@"; then
    echo "FAIL: expected script to accept arguments: $*" >&2
    exit 1
  fi
}

assert_rejects() {
  if "${SCRIPT}" "$@" 2>/dev/null; then
    echo "FAIL: expected script to reject arguments: $*" >&2
    exit 1
  fi
}

main "$@"
