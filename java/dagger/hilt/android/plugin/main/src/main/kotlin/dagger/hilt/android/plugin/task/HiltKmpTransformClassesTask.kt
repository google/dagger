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

package dagger.hilt.android.plugin.task

import dagger.hilt.android.plugin.transform.AndroidEntryPointClassVisitor
import dagger.hilt.android.plugin.util.forEachZipEntry
import java.io.BufferedOutputStream
import java.util.TreeMap
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.zip.ZipInputStream
import org.gradle.api.DefaultTask
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type

/**
 * Transforms `@AndroidEntryPoint`-annotated classes in Kotlin Multiplatform Android Library
 * projects using [AndroidEntryPointClassVisitor].
 *
 * Workaround for AGP 9.0's `KmpTaskManager.createMainVariantTasks` not creating
 * `TransformClassesWithAsmTask` for `com.android.kotlin.multiplatform.library` main variants even
 * when visitors are registered via `variant.instrumentation.transformClassesWith(...)`.
 */
@CacheableTask
abstract class HiltKmpTransformClassesTask : DefaultTask() {

  @get:Classpath abstract val inputJars: ListProperty<RegularFile>

  @get:Classpath abstract val inputDirectories: ListProperty<Directory>

  @get:OutputFile abstract val outputJar: RegularFileProperty

  @TaskAction
  fun transform() {
    val entries = TreeMap<String, ByteArray>()
    val allClassFqns = mutableSetOf<String>()
    val instrumentableEntryPaths = mutableSetOf<String>()
    val onReceiveMarkedFqns = mutableSetOf<String>()

    fun recordEntry(entryPath: String, readBytes: () -> ByteArray) {
      if (entryPath in entries) return
      val bytes = readBytes()
      entries[entryPath] = bytes
      if (!entryPath.endsWith(".class")) return
      ClassReader(bytes)
        .accept(
          object : ClassVisitor(Opcodes.ASM9) {
            private lateinit var classFqn: String

            override fun visit(
              version: Int,
              access: Int,
              name: String,
              signature: String?,
              superName: String?,
              interfaces: Array<out String>?,
            ) {
              classFqn = name.replace('/', '.')
              allClassFqns.add(classFqn)
            }

            override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
              val fqn = Type.getType(descriptor).className
              if (fqn in AndroidEntryPointClassVisitor.ANDROID_ENTRY_POINT_ANNOTATIONS) {
                instrumentableEntryPaths.add(entryPath)
              }
              if (fqn == AndroidEntryPointClassVisitor.ON_RECEIVE_MARKER_ANNOTATION) {
                onReceiveMarkedFqns.add(classFqn)
              }
              return null
            }
          },
          ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES,
        )
    }

    inputDirectories.get().map { it.asFile }.filter { it.exists() }.forEach { root ->
      root.walkTopDown().filter { it.isFile }.forEach { file ->
        recordEntry(file.relativeTo(root).invariantSeparatorsPath) { file.readBytes() }
      }
    }
    inputJars.get().map { it.asFile }.filter { it.exists() }.forEach { jarFile ->
      ZipInputStream(jarFile.inputStream().buffered()).forEachZipEntry { inputStream, zipEntry ->
        if (!zipEntry.isDirectory) {
          recordEntry(zipEntry.name) { inputStream.readBytes() }
        }
      }
    }

    val outFile = outputJar.get().asFile
    outFile.parentFile?.mkdirs()
    JarOutputStream(BufferedOutputStream(outFile.outputStream())).use { jarOut ->
      entries.forEach { (entryPath, rawBytes) ->
        val finalBytes =
          if (entryPath in instrumentableEntryPaths) {
            transformClass(rawBytes, allClassFqns, onReceiveMarkedFqns)
          } else {
            rawBytes
          }
        jarOut.putNextEntry(JarEntry(entryPath).apply { time = 0L })
        jarOut.write(finalBytes)
        jarOut.closeEntry()
      }
    }
  }

  private fun transformClass(
    bytes: ByteArray,
    allClassFqns: Set<String>,
    onReceiveMarkedFqns: Set<String>,
  ): ByteArray {
    fun requireSuperclass(superclassFqn: String) {
      check(superclassFqn in allClassFqns) {
        "Cannot load Hilt generated superclass '$superclassFqn'. " +
          "In Kotlin Multiplatform Android Library projects, ensure `withJava()` is enabled " +
          "inside `kotlin { androidLibrary { ... } }` and the Hilt compiler is configured on " +
          "`kspAndroid` so Hilt's generated Java classes are compiled."
      }
    }
    val classReader = ClassReader(bytes)
    val classWriter = ClassWriter(classReader, ClassWriter.COMPUTE_MAXS)
    val visitor =
      AndroidEntryPointClassVisitor(
        apiVersion = Opcodes.ASM9,
        nextClassVisitor = classWriter,
        hasOnReceiveBytecodeInjectionMarker = { superclassFqn ->
          requireSuperclass(superclassFqn)
          superclassFqn in onReceiveMarkedFqns
        },
      )
    classReader.accept(visitor, 0)
    requireSuperclass(visitor.newSuperclassName.replace('/', '.'))
    return classWriter.toByteArray()
  }
}
