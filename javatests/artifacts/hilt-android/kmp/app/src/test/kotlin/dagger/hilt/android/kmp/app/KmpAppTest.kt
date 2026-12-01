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

package dagger.hilt.android.kmp.app

import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.kmp.lib.KmpActivity
import dagger.hilt.android.kmp.lib.KmpDependency
import dagger.hilt.android.kmp.lib.KmpEntryPointHelper
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.P], application = HiltTestApplication::class)
class KmpAppTest {
  @get:Rule val rule = HiltAndroidRule(this)

  @Inject lateinit var kmpDependency: KmpDependency

  @Test
  fun testAppInjectionFromKmpLibraries() {
    rule.inject()
    assertThat(kmpDependency.greeting.text).isEqualTo("Hello from KMP (deep-kmp-value)")
    assertThat(KmpEntryPointHelper.getDeepValue(ApplicationProvider.getApplicationContext()))
      .isEqualTo("deep-kmp-value")
  }

  @Test
  fun verifyAppActivity() {
    ActivityScenario.launch(AppActivity::class.java).use { scenario ->
      scenario.onActivity { activity ->
        assertThat(activity::class.java.superclass?.simpleName).isEqualTo("Hilt_AppActivity")
        assertThat(activity.kmpDependency.greeting.text)
          .isEqualTo("Hello from KMP (deep-kmp-value)")
      }
    }
  }

  @Test
  fun verifyKmpLibraryActivity() {
    ActivityScenario.launch(KmpActivity::class.java).use { scenario ->
      scenario.onActivity { activity ->
        assertThat(activity::class.java.superclass?.simpleName).isEqualTo("Hilt_KmpActivity")
        assertThat(activity.kmpDependency.greeting.text)
          .isEqualTo("Hello from KMP (deep-kmp-value)")
        assertThat(activity.viewModel.kmpDependency.greeting.text)
          .isEqualTo("Hello from KMP (deep-kmp-value)")
      }
    }
  }
}
