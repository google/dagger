/*
 * Copyright (C) 2026 The Dagger Authors.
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

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import com.android.build.api.variant.Component
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Returns the compiled Kotlin classes directories for the KMP Android compilation corresponding to
 * [variant].
 *
 * Kept in a separate file from [dagger.hilt.android.plugin.HiltGradlePlugin] so that
 * [KotlinMultiplatformExtension] (a `compileOnly` dependency) is never loaded in pure-Java Android
 * projects that do not apply the Kotlin Gradle plugin.
 */
internal fun getKmpCompilationClassesDirs(
  project: Project,
  variant: Component,
): FileCollection {
  val classesDirs =
    project.extensions
      .findByType(KotlinMultiplatformExtension::class.java)
      ?.targets
      ?.filterIsInstance<KotlinMultiplatformAndroidLibraryTarget>()
      ?.flatMap { it.compilations }
      ?.firstOrNull { it.componentName == variant.name }
      ?.output
      ?.classesDirs
  return checkNotNull(classesDirs) {
    "Could not find Kotlin compilation classesDirs for KMP Android variant '${variant.name}'."
  }
}
