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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dagger.Component
import javax.inject.Inject
import javax.inject.Singleton
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KmpDeviceTest {

  class DeviceTestConsumer @Inject constructor(val service: KmpService)

  @Singleton
  @Component(modules = [KmpModule::class])
  interface DeviceTestComponent {
    fun consumer(): DeviceTestConsumer
  }

  @Test
  fun testDeviceTestComponent() {
    val component = DaggerKmpDeviceTest_DeviceTestComponent.create()
    assertThat(component.consumer().service.greeting.message()).isEqualTo("Hello from kmp-android")
  }
}
