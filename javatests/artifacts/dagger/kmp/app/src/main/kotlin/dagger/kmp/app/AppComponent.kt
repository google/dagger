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

package dagger.kmp.app

import dagger.Component
import dagger.Module
import dagger.Provides
import dagger.kmp.lib.KmpModule
import dagger.kmp.lib.KmpService
import javax.inject.Singleton

@Module
object AppModule {
  @Provides
  fun provideAppMessage(service: KmpService): String = "App -> ${service.greeting.message()}"
}

@Singleton
@Component(modules = [KmpModule::class, AppModule::class])
interface AppComponent {
  fun service(): KmpService
  fun appMessage(): String
}
