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

package dagger.hilt.android.kmp.lib

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.kmp.deep.DeepKmpEntryPoint
import dagger.hilt.android.kmp.deep.DeepKmpValue
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object KmpModule {
  @Provides
  @Singleton
  fun provideKmpGreeting(@DeepKmpValue deepValue: String): KmpGreeting =
    KmpGreeting("Hello from KMP ($deepValue)")
}

@Singleton
class KmpDependency @Inject constructor(val greeting: KmpGreeting)

object KmpEntryPointHelper {
  fun getDeepValue(context: Context): String =
    EntryPointAccessors.fromApplication(context, DeepKmpEntryPoint::class.java).deepValue()
}
