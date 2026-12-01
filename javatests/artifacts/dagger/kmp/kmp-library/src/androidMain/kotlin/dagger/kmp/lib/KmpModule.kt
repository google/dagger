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

package dagger.kmp.lib

import dagger.Binds
import dagger.Module
import dagger.Provides
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class KmpTag

@Singleton
class AndroidGreeting @Inject constructor(@KmpTag private val tag: String) : Greeting {
  override fun message(): String = "Hello from $tag"
}

@Singleton
class KmpService @Inject constructor(val greeting: Greeting)

@Module
abstract class KmpModule {
  @Binds
  abstract fun bindGreeting(impl: AndroidGreeting): Greeting

  companion object {
    @Provides
    @KmpTag
    fun provideTag(): String = "kmp-android"
  }
}
