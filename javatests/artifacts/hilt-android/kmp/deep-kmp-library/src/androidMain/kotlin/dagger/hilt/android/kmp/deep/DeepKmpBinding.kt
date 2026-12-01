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

package dagger.hilt.android.kmp.deep

import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DeepKmpValue

@Module
@InstallIn(SingletonComponent::class)
object DeepKmpModule {
  @Provides
  @DeepKmpValue
  fun provideDeepKmpValue(): String = "deep-kmp-value"
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DeepKmpEntryPoint {
  @DeepKmpValue
  fun deepValue(): String
}
