# Copyright (C) 2022 The Dagger Authors.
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

load("@rules_java//java:defs.bzl", "java_library")

# BUILD rules for https://github.com/square/kotlinpoet

package(default_visibility = ["//:src"])

# KotlinPoet 2.x publishes com.squareup:kotlinpoet as a KMP umbrella POM redirecting to
# com.squareup:kotlinpoet-jvm (which contains the actual classes). Export both so direct
# compilation sees the classes while POM generation retains com.squareup:kotlinpoet.
java_library(
    name = "kotlinpoet",
    exports = [
        "@maven//:com_squareup_kotlinpoet",
        "@maven//:com_squareup_kotlinpoet_jvm",
    ],
)

alias(
    name = "interop-ksp",
    actual = "@maven//:com_squareup_kotlinpoet_ksp",
)
