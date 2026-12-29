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
# Description:
#   Tests for internal Hilt lifecycle helpers.

load("@rules_android//rules:rules.bzl", "android_local_test")
load("//:build_defs.bzl", "TEST_MANIFEST_VALUES")

package(default_visibility = ["//:src"])

android_local_test(
    name = "RetainedLifecycleImplTest",
    size = "small",
    srcs = ["RetainedLifecycleImplTest.java"],
    manifest = "AndroidManifest.xml",
    manifest_values = TEST_MANIFEST_VALUES,
    deps = [
        "//:android_local_test_exports",
        "//hilt-android/main/java/dagger/hilt/android/internal/lifecycle",
        "//hilt-android/main/java/dagger/hilt/android/lifecycle:retained_lifecycle",
        "//third_party/java/guava:testlib",
        "//third_party/java/junit",
        "//third_party/java/truth",
    ],
)
