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

package dagger.functional.assisted.subpackage;

import javax.inject.Inject;

/** A client that requests {@code GenericFoo.Factory} with a package-private type argument. */
public final class InaccessibleTypeArgClient {
  static final class PackagePrivateArg {}

  private final GenericFoo.Factory<PackagePrivateArg> factory;

  @Inject
  InaccessibleTypeArgClient(GenericFoo.Factory<PackagePrivateArg> factory) {
    this.factory = factory;
  }

  public Object createFoo() {
    PackagePrivateArg arg = new PackagePrivateArg();
    GenericFoo<PackagePrivateArg> foo = factory.create(arg);
    if (foo.assistedDep != arg) {
      throw new AssertionError("Expected foo.assistedDep to match arg");
    }
    return foo;
  }
}
