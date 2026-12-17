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

load("@rules_shell//shell:sh_test.bzl", "sh_test")

package(default_visibility = ["//visibility:private"])

sh_test(
    name = "validate_dagger_version_test",
    size = "small",
    srcs = ["validate_dagger_version_test.sh"],
    args = [
        "$(rootpath //util:validate-dagger-version.sh)",
    ],
    data = [
        "//util:validate-dagger-version.sh",
    ],
)

sh_test(
    name = "validate_release_version_test",
    size = "small",
    srcs = ["validate_release_version_test.sh"],
    args = [
        "$(rootpath //util:validate-release-version.sh)",
        "$(rootpath //util:validate-dagger-version.sh)",
    ],
    data = [
        "//util:validate-dagger-version.sh",
        "//util:validate-release-version.sh",
    ],
)
