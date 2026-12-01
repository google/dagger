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

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.P], application = HiltTestApplication::class)
class KmpLibraryHostTest {
  @get:Rule val rule = HiltAndroidRule(this)

  @BindValue val boundNumber: Int = 42

  @Inject lateinit var kmpDependency: KmpDependency

  @Inject @JvmField var injectedNumber: Int = 0

  @AndroidEntryPoint
  class HostTestActivity : ComponentActivity() {
    @Inject lateinit var kmpDependency: KmpDependency
  }

  @Test
  fun testInjectionAndTransitiveDeepKmpBinding() {
    rule.inject()
    assertThat(kmpDependency.greeting.text).isEqualTo("Hello from KMP (deep-kmp-value)")
    assertThat(injectedNumber).isEqualTo(42)
    assertThat(KmpEntryPointHelper.getDeepValue(ApplicationProvider.getApplicationContext()))
      .isEqualTo("deep-kmp-value")
  }

  @Test
  fun testKmpActivityTransformedAndInjected() {
    val activity = Robolectric.buildActivity(KmpActivity::class.java).setup().get()
    assertThat(activity::class.java.superclass?.simpleName).isEqualTo("Hilt_KmpActivity")
    assertThat(activity.kmpDependency.greeting.text)
      .isEqualTo("Hello from KMP (deep-kmp-value)")
    assertThat(activity.viewModel.kmpDependency.greeting.text)
      .isEqualTo("Hello from KMP (deep-kmp-value)")
  }

  @Test
  fun testHostTestActivityTransformedAndInjected() {
    val activity = Robolectric.buildActivity(HostTestActivity::class.java).setup().get()
    assertThat(activity::class.java.superclass?.simpleName)
      .isEqualTo("Hilt_KmpLibraryHostTest_HostTestActivity")
    assertThat(activity.kmpDependency.greeting.text)
      .isEqualTo("Hello from KMP (deep-kmp-value)")
  }
}
