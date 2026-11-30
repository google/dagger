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

import dagger.assisted.Assisted;
import dagger.assisted.AssistedFactory;
import dagger.assisted.AssistedInject;

/** A generic assisted-injected type whose factory can be instantiated with client types. */
public final class GenericFoo<T> {
  public final Dep dep;
  public final T assistedDep;

  @AssistedInject
  GenericFoo(Dep dep, @Assisted T assistedDep) {
    this.dep = dep;
    this.assistedDep = assistedDep;
  }

  @AssistedFactory
  public interface Factory<T> {
    GenericFoo<T> create(T assistedDep);
  }
}
