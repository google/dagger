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

"""Custom toolchains for Dagger's own Bazel builds.

Kept in a dedicated package and registered via --extra_toolchains in .bazelrc
so external Bzlmod consumers depending on @dagger// never load or inherit them.
"""

load("@io_bazel_rules_kotlin//kotlin:core.bzl", "define_kt_toolchain")

package(default_visibility = ["//visibility:public"])

# Custom Kotlin toolchain pinning explicit language, API, and JVM target versions
# rather than relying on rules_kotlin's defaults.
define_kt_toolchain(
    name = "dagger_kotlin_toolchain",
    api_version = "2.1",
    jvm_target = "1.8",
    language_version = "2.1",
)
