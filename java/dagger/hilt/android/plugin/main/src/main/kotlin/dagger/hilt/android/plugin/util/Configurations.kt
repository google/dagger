/*
 * Copyright (C) 2022 The Dagger Authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dagger.hilt.android.plugin.util

import com.android.build.api.variant.AndroidTest
import com.android.build.api.variant.Component
import com.android.build.api.variant.KotlinMultiplatformAndroidVariant
import com.android.build.api.variant.UnitTest

internal fun getKaptConfigName(variant: Component) = getConfigName(variant, "kapt")

internal fun getKspConfigName(variant: Component, isKmpProject: Boolean = false): String {
  if (isKmpProject) {
    // KSP names the main KMP Android configuration `kspAndroid` rather than `kspAndroidMain`.
    // https://github.com/google/ksp#kotlin-multiplatform-kmp
    return if (variant is KotlinMultiplatformAndroidVariant) {
      "kspAndroid"
    } else {
      "ksp${variant.name.capitalize()}"
    }
  }
  return getConfigName(variant, "ksp")
}

internal fun getConfigName(
  variant: Component,
  prefix: String? = null,
  isKmpProject: Boolean = false,
): String {
  // Config names don't follow the usual task name conventions:
  // <Variant Name>   -> <Config Name>
  // debug            -> <prefix>Debug
  // debugAndroidTest -> <prefix>AndroidTestDebug
  // debugUnitTest    -> <prefix>TestDebug
  // release          -> <prefix>Release
  // releaseUnitTest  -> <prefix>TestRelease
  //
  // In KMP Android library projects, variant names already match the configuration names
  // (KSP main configuration is handled separately in getKspConfigName):
  // androidMain       -> <prefix>AndroidMain
  // androidHostTest   -> <prefix>AndroidHostTest
  // androidDeviceTest -> <prefix>AndroidDeviceTest
  return if (isKmpProject) {
    variant.name
  } else {
    when (variant) {
      is AndroidTest -> "androidTest${variant.name.substringBeforeLast("AndroidTest").capitalize()}"
      is UnitTest -> "test${variant.name.substringBeforeLast("UnitTest").capitalize()}"
      else -> variant.name
    }
  }.let { name ->
    prefix?.let { "$prefix${name.capitalize()}" } ?: name
  }
}
