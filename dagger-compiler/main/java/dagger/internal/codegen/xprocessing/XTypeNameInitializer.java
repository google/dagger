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

package dagger.internal.codegen.xprocessing;

import androidx.room3.compiler.codegen.XClassName;
import androidx.room3.compiler.codegen.XTypeName;

/** Initializes {@link XTypeName} in an order that is safe when processors run in parallel. */
public final class XTypeNameInitializer {

  /**
   * Ensures that {@link XTypeName} is initialized.
   *
   * <p>{@link XClassName} extends {@link XTypeName}, and {@link XTypeName}'s static initializer
   * creates {@link XClassName}s. If one thread initializes {@link XTypeName} while another
   * initializes {@link XClassName}, each waits for the other's class initialization lock forever.
   * Build tools can run processors for several modules in parallel in a shared class loader, so
   * Dagger's published processors call this from their static initializers, before they use either
   * class.
   */
  public static void ensureInitialized() {
    try {
      Class.forName(
          XTypeName.class.getName(),
          /* initialize= */ true,
          XTypeName.class.getClassLoader());
    } catch (ClassNotFoundException e) {
      throw new LinkageError("Could not initialize XTypeName", e);
    }
  }

  private XTypeNameInitializer() {}
}
