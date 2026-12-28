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

package dagger.internal.codegen;

import static com.google.common.truth.Truth.assertWithMessage;

import com.google.common.base.Splitter;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

/** Tests that processors can be initialized in parallel in a shared class loader. */
@RunWith(JUnit4.class)
public final class ParallelProcessorInitializationTest {
  private static final int ATTEMPTS = 20;
  private static final String X_TYPE_NAME = "androidx.room3.compiler.codegen.XTypeName";
  private static final String X_CLASS_NAME = "androidx.room3.compiler.codegen.XClassName";

  // Regression test for https://github.com/google/dagger/issues/5467
  @Test
  public void kspComponentProcessor() throws Exception {
    assertInitializesInParallel("dagger.internal.codegen.KspComponentProcessor");
  }

  @Test
  public void componentProcessor() throws Exception {
    assertInitializesInParallel("dagger.internal.codegen.ComponentProcessor");
  }

  private static void assertInitializesInParallel(String processor) throws Exception {
    ImmutableList.Builder<URL> classpath = ImmutableList.builder();
    for (String path :
        Splitter.on(File.pathSeparatorChar).split(System.getProperty("java.class.path"))) {
      classpath.add(new File(path).toURI().toURL());
    }
    URL[] urls = classpath.build().toArray(new URL[0]);
    ExecutorService executor =
        Executors.newCachedThreadPool(
            runnable -> {
              Thread thread = new Thread(runnable);
              // Threads stuck in class initialization can't be interrupted.
              thread.setDaemon(true);
              return thread;
            });
    for (int i = 0; i < ATTEMPTS; i++) {
      // Classes are only initialized once per class loader, so use a new one each time.
      try (URLClassLoader classLoader =
          new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
        CyclicBarrier barrier = new CyclicBarrier(2);
        ImmutableList.Builder<Future<?>> futures = ImmutableList.builder();
        for (String className : ImmutableSet.of(X_TYPE_NAME, X_CLASS_NAME)) {
          futures.add(
              executor.submit(
                  () -> {
                    barrier.await();
                    Class.forName(processor, /* initialize= */ true, classLoader);
                    return Class.forName(className, /* initialize= */ true, classLoader);
                  }));
        }
        for (Future<?> future : futures.build()) {
          try {
            future.get(30, TimeUnit.SECONDS);
          } catch (TimeoutException e) {
            assertWithMessage("Class initialization deadlocked on attempt %s", i + 1).fail();
          }
        }
      }
    }
  }
}
