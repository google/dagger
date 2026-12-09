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

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Functional tests verifying that the Hilt Android Gradle plugin configures and builds an Android
 * subproject cleanly under Gradle Isolated Projects.
 */
class IsolatedProjectsTest {

  @get:Rule val testProjectDir = TemporaryFolder()

  // Regression test for https://github.com/google/dagger/issues/5426: verify that reading the
  // optional `dagger.hilt.fastInit` Gradle property in a subproject does not trigger a parent
  // project lookup under Gradle Isolated Projects.
  @Test
  fun test_isolatedProjects_subprojectAssembleDebug() {
    writeProjectFiles()

    // TODO: https://github.com/google/dagger/issues/5426 - Expect build() to succeed and store
    // the Configuration Cache entry once isFastInitEnabled reads `dagger.hilt.fastInit` via
    // providers.gradleProperty(...) instead of project.findProperty(...).
    val result = createRunner(":app:assembleDebug").buildAndFail()
    assertThat(result.output)
      .contains("Project ':app' cannot dynamically look up a property in the parent project ':'")
    assertThat(result.output).contains("isFastInitEnabled")
    assertThat(result.output).contains("Configuration cache entry discarded")
  }

  // Verify overriding `dagger.hilt.fastInit` via command line succeeds, stores a Configuration
  // Cache entry, and logs the override under Gradle Isolated Projects.
  @Test
  fun test_isolatedProjects_fastInitOverride() {
    writeProjectFiles()

    val result =
      createRunner(":app:assembleDebug", "-Pdagger.hilt.fastInit=false", "--info").build()
    assertThat(result.output).contains("Configuration cache entry stored.")
    assertThat(result.output)
      .contains("[Hilt] Overriding dagger.hilt.fastInit to false from command line.")
  }

  private fun writeProjectFiles() {
    writeFile(
      "gradle.properties",
      """
      org.gradle.jvmargs=-XX:MaxMetaspaceSize=1g
      org.gradle.unsafe.isolated-projects=true
      """,
    )
    writeFile(
      "settings.gradle",
      """
      dependencyResolutionManagement {
        repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
        repositories {
          mavenLocal()
          google()
          mavenCentral()
        }
      }
      include ':app'
      """,
    )
    writeFile("build.gradle", "")
    writeFile(
      "app/build.gradle",
      """
      plugins {
        id 'com.android.application'
        id 'com.google.dagger.hilt.android'
      }

      android {
        compileSdkVersion 36
        buildToolsVersion "36.0.0"
        namespace = "minimal"

        defaultConfig {
          applicationId "plugin.test"
          minSdkVersion 21
          targetSdkVersion 36
        }

        compileOptions {
          sourceCompatibility JavaVersion.VERSION_11
          targetCompatibility JavaVersion.VERSION_11
        }
      }

      dependencies {
        implementation(platform('org.jetbrains.kotlin:kotlin-bom:2.2.0'))
        implementation 'androidx.appcompat:appcompat:1.1.0'
        implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'
        annotationProcessor 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'
      }
      """,
    )
    writeFile(
      "app/src/main/AndroidManifest.xml",
      """
      <?xml version="1.0" encoding="utf-8"?>
      <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        <application android:name=".MyApp" />
      </manifest>
      """,
    )
    writeFile(
      "app/src/main/java/minimal/MyApp.java",
      """
      package minimal;

      import android.app.Application;
      import dagger.hilt.android.HiltAndroidApp;

      @HiltAndroidApp
      public class MyApp extends Application {}
      """,
    )
  }

  private fun createRunner(vararg args: String): GradleRunner =
    GradleRunner.create()
      .withProjectDir(testProjectDir.root)
      .withArguments("--stacktrace", *args)
      .withPluginClasspath()
      .forwardOutput()

  private fun writeFile(relPath: String, content: String): File {
    val file = File(testProjectDir.root, relPath)
    file.parentFile.mkdirs()
    file.writeText(content.trimIndent())
    return file
  }
}
