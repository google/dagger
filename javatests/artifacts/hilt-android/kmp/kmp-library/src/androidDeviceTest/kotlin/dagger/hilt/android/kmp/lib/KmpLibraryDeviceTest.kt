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

import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class KmpLibraryDeviceTest {
  @get:Rule val rule = HiltAndroidRule(this)

  @Inject lateinit var kmpDependency: KmpDependency

  @AndroidEntryPoint
  class DeviceTestActivity : ComponentActivity() {
    @Inject lateinit var kmpDependency: KmpDependency
  }

  @Test
  fun testDeviceInjection() {
    rule.inject()
    assertThat(kmpDependency.greeting.text).isEqualTo("Hello from KMP (deep-kmp-value)")
    assertThat(DeviceTestActivity::class.java.superclass?.simpleName)
      .isEqualTo("Hilt_KmpLibraryDeviceTest_DeviceTestActivity")
  }
}
