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
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.util.zip.ZipFile
import javassist.bytecode.ClassFile
import javassist.bytecode.Opcode
import javassist.bytecode.SignatureAttribute
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Functional tests for Hilt Android Gradle Plugin support with Kotlin Multiplatform Android
 * Library (`com.android.kotlin.multiplatform.library`) projects.
 */
class KmpAndroidLibraryTest {

  @get:Rule val testProjectDir = TemporaryFolder()

  private fun writeGradleProperties() {
    File(testProjectDir.root, "gradle.properties")
      .writeText(
        """
        org.gradle.jvmargs=-XX:MaxMetaspaceSize=1g
        # TODO: Remove once https://github.com/google/ksp/issues/2729 is fixed.
        android.disallowKotlinSourceSets=false
        """
          .trimIndent()
      )
  }

  private fun writeBuildFile(
    androidLibraryOptions: String = "withJava()",
    extraDependencies: String = "",
    hiltOptions: String = "",
  ) {
    File(testProjectDir.root, "build.gradle")
      .writeText(
        """
        plugins {
          id 'org.jetbrains.kotlin.multiplatform'
          id 'com.android.kotlin.multiplatform.library'
          id 'com.google.devtools.ksp'
          id 'com.google.dagger.hilt.android'
        }

        kotlin {
          androidLibrary {
            namespace 'minimal.kmp'
            compileSdk 36
            minSdk 21
            $androidLibraryOptions
          }
        }

        allprojects {
          repositories {
            mavenLocal()
            google()
            mavenCentral()
          }
        }

        dependencies {
          add("androidMainImplementation", "androidx.appcompat:appcompat:1.3.1")
          add("androidMainImplementation", "com.google.dagger:hilt-android:LOCAL-SNAPSHOT")
          add("kspAndroid", "com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT")
          $extraDependencies
        }

        ${if (hiltOptions.isNotEmpty()) "hilt {\n$hiltOptions\n}" else ""}
        """
          .trimIndent()
      )
  }

  private fun addSrc(sourceSet: String, relPath: String, content: String): File {
    val file = File(testProjectDir.root, "src/$sourceSet/kotlin/$relPath")
    file.parentFile.mkdirs()
    file.writeText(content.trimIndent())
    return file
  }

  private fun createRunner(vararg args: String): GradleRunner =
    GradleRunner.create()
      .withProjectDir(testProjectDir.root)
      .withArguments("--stacktrace", *args)
      .withPluginClasspath()
      .forwardOutput()

  private fun readAarClassFiles(): Map<String, ByteArray> {
    val aarDir = File(testProjectDir.root, "build/outputs/aar")
    val aarFile =
      aarDir.listFiles()?.firstOrNull { it.extension == "aar" }
        ?: error("No AAR found in ${aarDir.path}")
    val classesJarBytes =
      ZipFile(aarFile).use { aarZip ->
        val entry = aarZip.getEntry("classes.jar") ?: error("classes.jar not found in $aarFile")
        aarZip.getInputStream(entry).readBytes()
      }
    val tempJar = File(testProjectDir.root, "build/tmp-aar-classes.jar")
    tempJar.writeBytes(classesJarBytes)
    return ZipFile(tempJar).use { classesZip ->
      classesZip.entries().asSequence().filter { !it.isDirectory }.associate { entry ->
        entry.name to classesZip.getInputStream(entry).readBytes()
      }
    }
  }

  private fun parseClassFile(bytes: ByteArray): ClassFile =
    ClassFile(DataInputStream(ByteArrayInputStream(bytes)))

  private fun invokedSpecialTargets(classFile: ClassFile, methodName: String): List<String> {
    val method = classFile.methods.first { it.name == methodName }
    val constPool = classFile.constPool
    val iterator = method.codeAttribute.iterator()
    val targets = mutableListOf<String>()
    while (iterator.hasNext()) {
      val pos = iterator.next()
      if (iterator.byteAt(pos) == Opcode.INVOKESPECIAL) {
        val index = iterator.u16bitAt(pos + 1)
        targets.add(
          "${constPool.getMethodrefClassName(index)}.${constPool.getMethodrefName(index)}"
        )
      }
    }
    return targets
  }

  @Test
  fun test_basicKmpLibrary_withInject_generatesFactory() {
    writeGradleProperties()
    writeBuildFile()
    addSrc(
      "androidMain",
      "minimal/kmp/KmpDep.kt",
      """
      package minimal.kmp

      import javax.inject.Inject

      class KmpDep @Inject constructor()
      """,
    )

    val result = createRunner("assemble").build()
    assertThat(result.task(":hiltTransformClassesAndroidMain")?.outcome)
      .isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":assemble")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(readAarClassFiles()).containsKey("minimal/kmp/KmpDep_Factory.class")
  }

  @Test
  fun test_androidEntryPoint_transformedAndModuleAggregated() {
    writeGradleProperties()
    writeBuildFile()
    addSrc(
      "androidMain",
      "minimal/kmp/KmpModule.kt",
      """
      package minimal.kmp

      import dagger.Module
      import dagger.Provides
      import dagger.hilt.InstallIn
      import dagger.hilt.components.SingletonComponent

      interface KmpService {
        fun message(): String
      }

      @Module
      @InstallIn(SingletonComponent::class)
      object KmpModule {
        @Provides
        fun provideKmpService(): KmpService = object : KmpService {
          override fun message() = "from KmpModule"
        }
      }
      """,
    )
    addSrc(
      "androidMain",
      "minimal/kmp/KmpActivity.kt",
      """
      package minimal.kmp

      import android.os.Bundle
      import androidx.appcompat.app.AppCompatActivity
      import dagger.hilt.android.AndroidEntryPoint
      import javax.inject.Inject

      abstract class BaseActivity<T> : AppCompatActivity()

      @AndroidEntryPoint
      class KmpActivity : BaseActivity<String>() {
        @Inject lateinit var service: KmpService

        override fun onCreate(savedInstanceState: Bundle?) {
          super.onCreate(savedInstanceState)
          if (savedInstanceState == null) {
            println(service.message())
          }
        }

        @AndroidEntryPoint
        class NestedActivity : AppCompatActivity() {
          @Inject lateinit var service: KmpService
        }
      }
      """,
    )
    addSrc(
      "androidMain",
      "minimal/kmp/KmpReceiver.kt",
      """
      package minimal.kmp

      import android.content.BroadcastReceiver
      import android.content.Context
      import android.content.Intent
      import dagger.hilt.android.AndroidEntryPoint
      import javax.inject.Inject

      @AndroidEntryPoint
      class KmpReceiver : BroadcastReceiver() {
        @Inject lateinit var service: KmpService

        override fun onReceive(context: Context, intent: Intent) {
          if (intent.action != null) {
            println(service.message())
          }
        }
      }
      """,
    )

    val result = createRunner("assemble", "--configuration-cache").build()
    assertThat(result.task(":hiltTransformClassesAndroidMain")?.outcome)
      .isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":assemble")?.outcome).isEqualTo(TaskOutcome.SUCCESS)

    val aarClasses = readAarClassFiles()
    assertThat(aarClasses).containsKey("hilt_aggregated_deps/_minimal_kmp_KmpModule.class")

    val activityClass = parseClassFile(aarClasses.getValue("minimal/kmp/KmpActivity.class"))
    assertThat(activityClass.superclass).isEqualTo("minimal.kmp.Hilt_KmpActivity")
    val signature = activityClass.getAttribute(SignatureAttribute.tag) as SignatureAttribute
    assertThat(signature.signature).isEqualTo("Lminimal/kmp/Hilt_KmpActivity<Ljava/lang/String;>;")
    assertThat(invokedSpecialTargets(activityClass, "onCreate"))
      .contains("minimal.kmp.Hilt_KmpActivity.onCreate")

    val nestedClass =
      parseClassFile(aarClasses.getValue("minimal/kmp/KmpActivity\$NestedActivity.class"))
    assertThat(nestedClass.superclass).isEqualTo("minimal.kmp.Hilt_KmpActivity_NestedActivity")

    val receiverClass = parseClassFile(aarClasses.getValue("minimal/kmp/KmpReceiver.class"))
    assertThat(receiverClass.superclass).isEqualTo("minimal.kmp.Hilt_KmpReceiver")
    assertThat(invokedSpecialTargets(receiverClass, "onReceive"))
      .contains("minimal.kmp.Hilt_KmpReceiver.onReceive")
  }

  @Test
  fun test_withoutWithJava_failsWithHelpfulError() {
    writeGradleProperties()
    writeBuildFile(androidLibraryOptions = "")
    addSrc(
      "androidMain",
      "minimal/kmp/KmpDep.kt",
      """
      package minimal.kmp

      import javax.inject.Inject

      class KmpDep @Inject constructor()
      """,
    )

    val result = createRunner("assemble").buildAndFail()
    assertThat(result.output)
      .contains(
        "The Hilt Android Gradle plugin requires Java compilation to be enabled in Kotlin " +
          "Multiplatform Android Library projects"
      )
    assertThat(result.output).contains("withJava()")
  }

  @Test
  fun test_hiltAndroidApp_rejectedInKmpLibrary() {
    writeGradleProperties()
    writeBuildFile()
    addSrc(
      "androidMain",
      "minimal/kmp/MyApp.kt",
      """
      package minimal.kmp

      import android.app.Application
      import dagger.hilt.android.HiltAndroidApp

      @HiltAndroidApp
      class MyApp : Application()
      """,
    )

    val result = createRunner("assemble").buildAndFail()
    assertThat(result.output)
      .contains(
        "Application class, minimal.kmp.MyApp, annotated with @HiltAndroidApp must be defined in " +
          "a Gradle android application module"
      )
  }

  @Test
  fun test_hostTestAndDeviceTest_withAggregatingTask() {
    writeGradleProperties()
    writeBuildFile(
      androidLibraryOptions =
        """
        withJava()
        withHostTest {}
        withDeviceTest {}
        """
          .trimIndent(),
      extraDependencies =
        """
        add("kspAndroidHostTest", "com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT")
        add("kspAndroidDeviceTest", "com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT")
        add("androidHostTestImplementation", "com.google.dagger:hilt-android-testing:LOCAL-SNAPSHOT")
        add("androidHostTestImplementation", "junit:junit:4.13.2")
        add("androidDeviceTestImplementation", "com.google.dagger:hilt-android-testing:LOCAL-SNAPSHOT")
        add("androidDeviceTestImplementation", "junit:junit:4.13.2")
        """
          .trimIndent(),
    )
    addSrc(
      "androidMain",
      "minimal/kmp/KmpModule.kt",
      """
      package minimal.kmp

      import androidx.appcompat.app.AppCompatActivity
      import dagger.Module
      import dagger.Provides
      import dagger.hilt.InstallIn
      import dagger.hilt.android.AndroidEntryPoint
      import dagger.hilt.components.SingletonComponent
      import javax.inject.Inject

      interface KmpService {
        fun message(): String
      }

      @Module
      @InstallIn(SingletonComponent::class)
      object KmpModule {
        @Provides
        fun provideKmpService(): KmpService = object : KmpService {
          override fun message() = "from KmpModule"
        }
      }

      @AndroidEntryPoint
      class KmpActivity : AppCompatActivity() {
        @Inject lateinit var service: KmpService
      }
      """,
    )
    addSrc(
      "androidHostTest",
      "minimal/kmp/KmpHostTest.kt",
      """
      package minimal.kmp

      import androidx.appcompat.app.AppCompatActivity
      import dagger.hilt.android.AndroidEntryPoint
      import dagger.hilt.android.testing.HiltAndroidRule
      import dagger.hilt.android.testing.HiltAndroidTest
      import javax.inject.Inject
      import org.junit.Assert.assertEquals
      import org.junit.Assert.assertNotNull
      import org.junit.Rule
      import org.junit.Test

      @AndroidEntryPoint
      class HostTestActivity : AppCompatActivity() {
        @Inject lateinit var service: KmpService
      }

      @HiltAndroidTest
      class KmpHostTest {
        @get:Rule val hiltRule = HiltAndroidRule(this)
        @Inject lateinit var service: KmpService
      }

      class KmpVerifyHostTest {
        @Test
        fun verifyHiltComponentsAndTransformedActivity() {
          assertNotNull(Class.forName("minimal.kmp.KmpHostTest_TestComponentDataSupplier"))
          assertNotNull(
            Class.forName(
              "dagger.hilt.android.internal.testing.root.DaggerDefault_HiltComponents_SingletonC"
            )
          )
          assertEquals("minimal.kmp.Hilt_KmpActivity", KmpActivity::class.java.superclass?.name)
          assertEquals(
            "minimal.kmp.Hilt_HostTestActivity",
            HostTestActivity::class.java.superclass?.name,
          )
        }
      }
      """,
    )
    addSrc(
      "androidDeviceTest",
      "minimal/kmp/KmpDeviceTest.kt",
      """
      package minimal.kmp

      import androidx.appcompat.app.AppCompatActivity
      import dagger.hilt.android.AndroidEntryPoint
      import dagger.hilt.android.testing.HiltAndroidRule
      import dagger.hilt.android.testing.HiltAndroidTest
      import javax.inject.Inject
      import org.junit.Rule
      import org.junit.Test

      @AndroidEntryPoint
      class DeviceTestActivity : AppCompatActivity() {
        @Inject lateinit var service: KmpService
      }

      @HiltAndroidTest
      class KmpDeviceTest {
        @get:Rule val hiltRule = HiltAndroidRule(this)
        @Inject lateinit var service: KmpService

        @Test
        fun testInject() {
          hiltRule.inject()
        }
      }
      """,
    )

    val result =
      createRunner(
          "testAndroidHostTest",
          "--tests",
          "minimal.kmp.KmpVerifyHostTest",
          "assembleAndroidTest",
          "--configuration-cache",
        )
        .build()
    assertThat(result.task(":hiltAggregateDepsAndroidHostTest")?.outcome)
      .isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":hiltJavaCompileAndroidHostTest")?.outcome)
      .isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":testAndroidHostTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":hiltAggregateDepsAndroidDeviceTest")?.outcome)
      .isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":hiltJavaCompileAndroidDeviceTest")?.outcome)
      .isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":assembleAndroidTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)

    val deviceTestActivityClass =
      File(
        testProjectDir.root,
        "build/intermediates/classes/androidDeviceTest/" +
          "transformAndroidDeviceTestClassesWithAsm/dirs/minimal/kmp/DeviceTestActivity.class",
      )
    assertThat(deviceTestActivityClass.exists()).isTrue()
    assertThat(parseClassFile(deviceTestActivityClass.readBytes()).superclass)
      .isEqualTo("minimal.kmp.Hilt_DeviceTestActivity")
  }

  @Test
  fun test_hostTestAndDeviceTest_withExperimentalClasspathAggregation() {
    File("src/test/data/java-libraryA").copyRecursively(File(testProjectDir.root, "libraryA"))
    File("src/test/data/java-libraryB").copyRecursively(File(testProjectDir.root, "libraryB"))
    File(testProjectDir.root, "settings.gradle")
      .writeText(
        """
        include ':libraryA'
        include ':libraryB'
        """
          .trimIndent()
      )
    writeGradleProperties()
    writeBuildFile(
      androidLibraryOptions =
        """
        withJava()
        withHostTest {}
        withDeviceTest {}
        """
          .trimIndent(),
      extraDependencies =
        """
        add("androidMainImplementation", project(":libraryA"))
        add("kspAndroidHostTest", "com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT")
        add("kspAndroidDeviceTest", "com.google.dagger:hilt-compiler:LOCAL-SNAPSHOT")
        add("androidHostTestImplementation", "com.google.dagger:hilt-android-testing:LOCAL-SNAPSHOT")
        add("androidHostTestImplementation", "junit:junit:4.13.2")
        add("androidDeviceTestImplementation", "com.google.dagger:hilt-android-testing:LOCAL-SNAPSHOT")
        add("androidDeviceTestImplementation", "junit:junit:4.13.2")
        """
          .trimIndent(),
      hiltOptions =
        """
        enableAggregatingTask = false
        enableExperimentalClasspathAggregation = true
        """
          .trimIndent(),
    )
    addSrc(
      "androidMain",
      "minimal/kmp/KmpDep.kt",
      """
      package minimal.kmp

      import javax.inject.Inject

      class KmpDep @Inject constructor()
      """,
    )
    addSrc(
      "androidHostTest",
      "minimal/kmp/KmpHostTest.kt",
      """
      package minimal.kmp

      import dagger.hilt.android.testing.HiltAndroidRule
      import dagger.hilt.android.testing.HiltAndroidTest
      import javax.inject.Inject
      import liba.LibraryA
      import org.junit.Assert.assertNotNull
      import org.junit.Rule
      import org.junit.Test

      @HiltAndroidTest
      class KmpHostTest {
        @get:Rule val hiltRule = HiltAndroidRule(this)
        @Inject lateinit var libraryA: LibraryA
      }

      class KmpVerifyHostTest {
        @Test
        fun verifyTransitiveBindingComponentGenerated() {
          assertNotNull(Class.forName("minimal.kmp.KmpHostTest_TestComponentDataSupplier"))
          assertNotNull(
            Class.forName(
              "dagger.hilt.android.internal.testing.root.DaggerDefault_HiltComponents_SingletonC"
            )
          )
        }
      }
      """,
    )
    addSrc(
      "androidDeviceTest",
      "minimal/kmp/KmpDeviceTest.kt",
      """
      package minimal.kmp

      import dagger.hilt.android.testing.HiltAndroidRule
      import dagger.hilt.android.testing.HiltAndroidTest
      import javax.inject.Inject
      import liba.LibraryA
      import org.junit.Rule
      import org.junit.Test

      @HiltAndroidTest
      class KmpDeviceTest {
        @get:Rule val hiltRule = HiltAndroidRule(this)
        @Inject lateinit var libraryA: LibraryA

        @Test
        fun testInject() {
          hiltRule.inject()
        }
      }
      """,
    )

    val result =
      createRunner(
          "testAndroidHostTest",
          "--tests",
          "minimal.kmp.KmpVerifyHostTest",
          "assembleAndroidTest",
        )
        .build()
    assertThat(result.task(":kspAndroidHostTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":testAndroidHostTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":kspAndroidDeviceTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
    assertThat(result.task(":assembleAndroidTest")?.outcome).isEqualTo(TaskOutcome.SUCCESS)
  }
}
