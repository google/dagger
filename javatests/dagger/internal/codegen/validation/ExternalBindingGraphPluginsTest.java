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

package dagger.internal.codegen.validation;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import dagger.spi.model.BindingGraph;
import dagger.spi.model.BindingGraphPlugin;
import dagger.spi.model.DaggerProcessingEnv;
import dagger.spi.model.DiagnosticReporter;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public final class ExternalBindingGraphPluginsTest {

  @Test
  public void visit_noPlugins_skipsGraphConversion() {
    ExternalBindingGraphPlugins externalPlugins =
        new ExternalBindingGraphPlugins(
            /* legacyPlugins= */ ImmutableSet.of(),
            /* plugins= */ ImmutableSet.of(),
            /* diagnosticReporterFactory= */ null,
            /* filer= */ null,
            /* processingEnv= */ null,
            /* processingOptions= */ ImmutableMap.of());
    externalPlugins.initializePlugins();

    // SpiModelBindingGraphConverter.toSpiModel is static and dereferences graph immediately;
    // passing null verifies graph conversion is skipped when no plugins are registered.
    assertThat(externalPlugins.visit(/* graph= */ null)).isTrue();
  }

  @Test
  public void visit_onlyDisabledPlugins_skipsGraphConversion() {
    AtomicBoolean initCalled = new AtomicBoolean(false);
    AtomicBoolean visitGraphCalled = new AtomicBoolean(false);
    BindingGraphPlugin disabledPlugin =
        new BindingGraphPlugin() {
          @Override
          public void init(DaggerProcessingEnv processingEnv, Map<String, String> options) {
            initCalled.set(true);
          }

          @Override
          public boolean isEnabled() {
            return false;
          }

          @Override
          public void visitGraph(
              BindingGraph bindingGraph, DiagnosticReporter diagnosticReporter) {
            visitGraphCalled.set(true);
          }
        };

    ExternalBindingGraphPlugins externalPlugins =
        new ExternalBindingGraphPlugins(
            /* legacyPlugins= */ ImmutableSet.of(),
            /* plugins= */ ImmutableSet.of(disabledPlugin),
            /* diagnosticReporterFactory= */ null,
            /* filer= */ null,
            /* processingEnv= */ null,
            /* processingOptions= */ ImmutableMap.of());
    externalPlugins.initializePlugins();

    assertThat(initCalled.get()).isTrue();
    // Passing null verifies SpiModelBindingGraphConverter.toSpiModel is skipped when all
    // registered plugins return isEnabled() == false.
    assertThat(externalPlugins.visit(/* graph= */ null)).isTrue();
    assertThat(visitGraphCalled.get()).isFalse();
  }

  @Test
  public void visit_beforeInitializePlugins_throws() {
    ExternalBindingGraphPlugins externalPlugins =
        new ExternalBindingGraphPlugins(
            /* legacyPlugins= */ ImmutableSet.of(),
            /* plugins= */ ImmutableSet.of(),
            /* diagnosticReporterFactory= */ null,
            /* filer= */ null,
            /* processingEnv= */ null,
            /* processingOptions= */ ImmutableMap.of());

    assertThrows(IllegalStateException.class, () -> externalPlugins.visit(/* graph= */ null));
  }
}
