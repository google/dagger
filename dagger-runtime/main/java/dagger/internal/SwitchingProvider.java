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

package dagger.internal;

import org.jspecify.annotations.Nullable;

/**
 * Interface for a component's switching provider that can provide instances based on an ID.
 *
 * <p>Note: This interface intentionally does not extend {@link Provider} so that generated
 * switching provider classes directly declare {@code implements SwitchingProvider<T>, Provider<T>},
 * ensuring child classloaders running with {@code -Xverify:none} load {@link Provider} when
 * loading the switching provider.
 */
public interface SwitchingProvider<T extends @Nullable Object> {
  T get(int id);
}
