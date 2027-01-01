/*
 * Copyright (C) 2020 The Dagger Authors.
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Functional test of the plugin
 *
 * To run these tests first deploy artifacts to local maven via util/install-local-snapshot.sh.
 */
class HiltGradlePluginTest {

  @get:Rule val testProjectDir = TemporaryFolder()

  lateinit var gradleRunner: GradleTestRunner

  @Before
  fun setup() {
    gradleRunner = GradleTestRunner(testProjectDir)
  }

  // Verify plugin configuration fails when runtime dependency is missing but plugin is applied.
  @Test
  fun test_missingLibraryDep() {
    gradleRunner.addDependencies("implementation 'androidx.appcompat:appcompat:1.1.0'")

    val result = gradleRunner.buildAndFail()
    assertThat(result.getOutput())
      .contains(
        "The Hilt Android Gradle plugin is applied but no " +
          "com.google.dagger:hilt-android dependency was found."
      )
  }

  // Verify plugin configuration fails when compiler dependency is missing but plugin is applied.
  @Test
  fun test_missingCompilerDep() {
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.1.0'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
    )

    val result = gradleRunner.buildAndFail()
    assertThat(result.getOutput())
      .contains(
        "The Hilt Android Gradle plugin is applied but no " +
          "com.google.dagger:hilt-compiler dependency was found."
      )
  }

  @Test
  fun test_non_application_project() {
    gradleRunner.addHiltOption("enableAggregatingTask = true")
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.1.0'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
      "annotationProcessor 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'",
    )
    gradleRunner.addSrc(
      srcPath = "minimal/MyApp.java",
      srcContent =
        """
        package minimal;

        import android.app.Application;

        @dagger.hilt.android.HiltAndroidApp
        public class MyApp extends Application { }
        """
          .trimIndent(),
    )
    gradleRunner.setAppClassName(".MyApp")
    gradleRunner.setIsAppProject(false)

    val result = gradleRunner.buildAndFail()
    assertThat(result.getOutput())
      .contains(
        "Application class, minimal.MyApp, annotated with @HiltAndroidApp must be defined in a " +
          "Gradle android application module (i.e. contains a build.gradle file with " +
          "`plugins { id 'com.android.application' }`)."
      )
  }

  // Verify that compiler options configured by the Hilt plugin (using fastInit
  // as a representative toggleable flag) are correctly propagated to the
  // Hilt aggregation compilation task (hiltJavaCompile).
  @Test
  fun test_compilerOptionPropagation_fastInitDisabled() {
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.1.0'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
      "annotationProcessor 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'",
    )
    gradleRunner.runAdditionalTasks("-Pdagger.hilt.fastInit=false")
    gradleRunner.runAdditionalTasks("verifyHiltArgs")

    gradleRunner.addAdditionalClosure(
      """
      tasks.register("verifyHiltArgs") {
          doLast {
              def hiltCompileTask = tasks.getByName("hiltJavaCompileDebug")
              def args = []
              hiltCompileTask.options.compilerArgumentProviders.each { provider ->
                  args.addAll(provider.asArguments())
              }
              if (args.contains("-Adagger.fastInit=enabled")) {
                  throw new GradleException("Expected fastInit to be disabled (absent), but args were: " + args)
              }
          }
      }
      """
        .trimIndent()
    )

    gradleRunner.build()
  }

  @Test
  fun test_compilerOptionPropagation_fastInitDefault() {
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.1.0'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
      "annotationProcessor 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'",
    )
    gradleRunner.runAdditionalTasks("verifyHiltArgs")

    gradleRunner.addAdditionalClosure(
      """
      tasks.register("verifyHiltArgs") {
          doLast {
              def hiltCompileTask = tasks.getByName("hiltJavaCompileDebug")
              def args = []
              hiltCompileTask.options.compilerArgumentProviders.each { provider ->
                  args.addAll(provider.asArguments())
              }
              if (!args.contains("-Adagger.fastInit=enabled")) {
                  throw new GradleException("Expected fastInit to be enabled by default, but args were: " + args)
              }
          }
      }
      """
        .trimIndent()
    )

    gradleRunner.build()
  }

  // Regression test for https://github.com/google/dagger/issues/5407: verify that fastInit is
  // propagated to hiltJavaCompile when JavaCompile tasks are configured eagerly.
  @Test
  fun test_compilerOptionPropagation_eagerJavaCompileConfiguration() {
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.1.0'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
      "annotationProcessor 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'",
    )
    gradleRunner.addSrc(
      srcPath = "minimal/MyApp.java",
      srcContent =
        """
        package minimal;

        import android.app.Application;
        import dagger.hilt.android.HiltAndroidApp;

        @HiltAndroidApp
        public class MyApp extends Application {}
        """
          .trimIndent(),
    )
    gradleRunner.setAppClassName(".MyApp")
    val compilerArgsFile = File(testProjectDir.root, "hiltJavaCompileArgs.txt")
    gradleRunner.addAdditionalClosure(
      """
      // Eagerly realizes every JavaCompile task as soon as it is registered.
      def argsFile = file('${compilerArgsFile.name}')
      tasks.withType(JavaCompile) {
        options.encoding = 'UTF-8'
        // Record the resolved javac args at execution time so the test can assert on them.
        if (name == 'hiltJavaCompileDebug') {
          doFirst { task ->
            argsFile.text = task.options.allCompilerArgs.join('\n')
          }
        }
      }
      """
        .trimIndent()
    )

    gradleRunner.build()

    val compilerArgs = compilerArgsFile.readLines()
    assertThat(compilerArgs)
      .containsAtLeast(
        "-Adagger.hilt.internal.useAggregatingRootProcessor=false",
        "-Adagger.hilt.android.internal.disableAndroidSuperclassValidation=true",
        "-Adagger.fastInit=enabled",
      )
  }

  @Test
  fun test_r8_hiltViewModel() {
    gradleRunner.addPluginId("com.google.devtools.ksp")
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.3.1'",
      "implementation 'androidx.lifecycle:lifecycle-viewmodel:2.5.1'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
      "ksp 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'",
    )
    gradleRunner.addAndroidOption(
      """
      buildTypes {
        debug {
          debuggable false
          minifyEnabled true
          proguardFiles getDefaultProguardFile('proguard-android-optimize.txt')
        }
      }
      """
        .trimIndent()
    )
    gradleRunner.addActivities("<activity android:name=\".MyActivity\"/>")
    gradleRunner.setAppClassName(".MyApp")
    gradleRunner.addSrc(
      srcPath = "minimal/MyApp.java",
      srcContent =
        """
        package minimal;

        import android.app.Application;
        import dagger.hilt.android.HiltAndroidApp;

        @HiltAndroidApp
        public class MyApp extends Application {}
        """
          .trimIndent(),
    )
    gradleRunner.addSrc(
      srcPath = "minimal/MyActivity.java",
      srcContent =
        """
        package minimal;

        import android.os.Bundle;
        import androidx.appcompat.app.AppCompatActivity;
        import androidx.lifecycle.ViewModel;
        import androidx.lifecycle.ViewModelProvider;
        import dagger.hilt.android.AndroidEntryPoint;
        import dagger.hilt.android.lifecycle.HiltViewModel;
        import javax.inject.Inject;

        @AndroidEntryPoint
        public class MyActivity extends AppCompatActivity {
          @Override
          protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            new ViewModelProvider(this).get(ViewModelA.class);
            new ViewModelProvider(this).get(ViewModelB.class);
          }

          @HiltViewModel
          static class ViewModelA extends ViewModel {
            @Inject
            ViewModelA() {}
          }

          @HiltViewModel
          static class ViewModelB extends ViewModel {
            @Inject
            ViewModelB() {}
          }
        }
        """
          .trimIndent(),
    )

    gradleRunner.build()

    val configFile = File(testProjectDir.root, "build/outputs/mapping/debug/configuration.txt")
    val configText = configFile.readText()
    assertThat(configText)
      .contains("-keep,allowobfuscation,allowshrinking class minimal.MyActivity\$ViewModelA")
    assertThat(configText)
      .contains("-keep,allowobfuscation,allowshrinking class minimal.MyActivity\$ViewModelB")
    val seedsFile = File(testProjectDir.root, "build/outputs/mapping/debug/seeds.txt")
    assertThat(seedsFile.readLines())
      .containsAtLeast("minimal.MyActivity\$ViewModelA", "minimal.MyActivity\$ViewModelB")
  }

  // Verify that -Pdagger.hilt.fastInit=true enables fastInit.
  @Test
  fun test_fastInitFlag_true() {
    val compilerArgsFile = setupFastInitPropertyTest("true")

    val result = gradleRunner.build()
    assertThat(result.getOutput())
      .contains("[Hilt] Overriding dagger.hilt.fastInit to true from command line.")
    assertThat(compilerArgsFile.readLines()).contains("-Adagger.fastInit=enabled")
  }

  // Verify that -Pdagger.hilt.fastInit=enabled enables fastInit
  // (https://github.com/google/dagger/issues/5475).
  @Test
  fun test_fastInitFlag_enabled() {
    val compilerArgsFile = setupFastInitPropertyTest("enabled")

    val result = gradleRunner.build()
    // TODO(b/602130241): Expect fastInit to be enabled (override logged as true and
    // -Adagger.fastInit=enabled present) once isFastInitEnabled() accepts "enabled" instead of
    // coercing it to false via String.toBoolean().
    assertThat(result.getOutput())
      .contains("[Hilt] Overriding dagger.hilt.fastInit to false from command line.")
    assertThat(compilerArgsFile.readLines()).doesNotContain("-Adagger.fastInit=enabled")
  }

  // Verify that -Pdagger.hilt.fastInit=DISABLED disables fastInit case-insensitively.
  @Test
  fun test_fastInitFlag_disabled() {
    val compilerArgsFile = setupFastInitPropertyTest("DISABLED")

    val result = gradleRunner.build()
    assertThat(result.getOutput())
      .contains("[Hilt] Overriding dagger.hilt.fastInit to false from command line.")
    assertThat(compilerArgsFile.readLines()).doesNotContain("-Adagger.fastInit=enabled")
  }

  // Verify that an unrecognized -Pdagger.hilt.fastInit value fails the build
  // (https://github.com/google/dagger/issues/5475).
  @Test
  fun test_fastInitFlag_invalidValue() {
    val compilerArgsFile = setupFastInitPropertyTest("invalid")

    // TODO(b/602130241): Expect buildAndFail() with an invalid-value error once
    // isFastInitEnabled() validates the property value instead of coercing unknown strings to
    // false via String.toBoolean().
    val result = gradleRunner.build()
    assertThat(result.getOutput())
      .contains("[Hilt] Overriding dagger.hilt.fastInit to false from command line.")
    assertThat(compilerArgsFile.readLines()).doesNotContain("-Adagger.fastInit=enabled")
  }

  // Verify that setting dagger.hilt.fastInit in annotationProcessorOptions fails with instructions
  // to pass true or false (https://github.com/google/dagger/issues/5475).
  @Test
  fun test_fastInitAnnotationProcessorOption_errorMessage() {
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.1.0'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
      "annotationProcessor 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'",
    )
    gradleRunner.addAndroidOption(
      "defaultConfig.javaCompileOptions.annotationProcessorOptions.arguments = " +
        "['dagger.hilt.fastInit': 'false']"
    )

    val result = gradleRunner.buildAndFail()
    // TODO(b/602130241): Expect the error message to suggest '-Pdagger.hilt.fastInit=true' or
    // '-Pdagger.hilt.fastInit=false' instead of '-Pdagger.hilt.fastInit=enabled'.
    assertThat(result.getOutput())
      .contains(
        "[Hilt]: The flag 'dagger.hilt.fastInit' can only be set via command line. i.e. " +
          "add '-Pdagger.hilt.fastInit=enabled' to your command line."
      )
  }

  private fun setupFastInitPropertyTest(propertyValue: String): File {
    gradleRunner.addDependencies(
      "implementation 'androidx.appcompat:appcompat:1.1.0'",
      "implementation 'com.google.dagger:hilt-android:LOCAL-SNAPSHOT'",
      "annotationProcessor 'com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT'",
    )
    gradleRunner.addSrc(
      srcPath = "minimal/MyApp.java",
      srcContent =
        """
        package minimal;

        import android.app.Application;
        import dagger.hilt.android.HiltAndroidApp;

        @HiltAndroidApp
        public class MyApp extends Application {}
        """
          .trimIndent(),
    )
    gradleRunner.setAppClassName(".MyApp")
    gradleRunner.runAdditionalTasks("-Pdagger.hilt.fastInit=$propertyValue")
    gradleRunner.runAdditionalTasks("--info")
    val compilerArgsFile = File(testProjectDir.root, "hiltJavaCompileArgs.txt")
    gradleRunner.addAdditionalClosure(
      """
      def argsFile = file('${compilerArgsFile.name}')
      tasks.withType(JavaCompile).configureEach {
        if (name == 'hiltJavaCompileDebug') {
          doFirst { task ->
            argsFile.text = task.options.allCompilerArgs.join('\n')
          }
        }
      }
      """
        .trimIndent()
    )
    return compilerArgsFile
  }
}
