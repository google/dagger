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

package dagger.hilt.android.internal.lifecycle;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.os.Build;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.google.common.testing.GcFinalization;
import dagger.hilt.android.lifecycle.RetainedLifecycle;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

@RunWith(AndroidJUnit4.class)
// Robolectric requires Java9 to run API 29 and above, so use API 28 instead
@Config(sdk = Build.VERSION_CODES.P)
public final class RetainedLifecycleImplTest {

  @Test
  public void dispatchOnCleared_invokesEachListenerOnce() {
    RetainedLifecycleImpl lifecycle = new RetainedLifecycleImpl();
    AtomicInteger firstCalls = new AtomicInteger();
    AtomicInteger secondCalls = new AtomicInteger();
    lifecycle.addOnClearedListener(firstCalls::incrementAndGet);
    lifecycle.addOnClearedListener(secondCalls::incrementAndGet);

    lifecycle.dispatchOnCleared();
    assertThat(firstCalls.get()).isEqualTo(1);
    assertThat(secondCalls.get()).isEqualTo(1);

    // Calling dispatchOnCleared() again after listeners are cleared must not double-fire.
    lifecycle.dispatchOnCleared();
    assertThat(firstCalls.get()).isEqualTo(1);
    assertThat(secondCalls.get()).isEqualTo(1);
  }

  @Test
  public void dispatchOnCleared_doesNotInvokeRemovedListener() {
    RetainedLifecycleImpl lifecycle = new RetainedLifecycleImpl();
    AtomicInteger calls = new AtomicInteger();
    RetainedLifecycle.OnClearedListener listener = calls::incrementAndGet;
    lifecycle.addOnClearedListener(listener);
    lifecycle.removeOnClearedListener(listener);

    lifecycle.dispatchOnCleared();
    assertThat(calls.get()).isEqualTo(0);
  }

  @Test
  public void dispatchOnCleared_releasesListenersWhileLifecycleRemainsReachable() {
    RetainedLifecycleImpl lifecycle = new RetainedLifecycleImpl();
    AtomicInteger calls = new AtomicInteger();
    WeakReference<RetainedLifecycle.OnClearedListener> listenerRef =
        registerCountingListener(lifecycle, calls);

    lifecycle.dispatchOnCleared();
    assertThat(calls.get()).isEqualTo(1);

    GcFinalization.awaitClear(listenerRef);

    // Keep lifecycle strongly reachable across GC and confirm it still rejects new listeners.
    assertThrows(IllegalStateException.class, () -> lifecycle.addOnClearedListener(() -> {}));
    assertThrows(IllegalStateException.class, () -> lifecycle.removeOnClearedListener(() -> {}));
  }

  @Test
  public void dispatchOnCleared_releasesListenersWhenListenerThrows() {
    RetainedLifecycleImpl lifecycle = new RetainedLifecycleImpl();
    RuntimeException expected = new RuntimeException("boom");
    WeakReference<RetainedLifecycle.OnClearedListener> throwingRef =
        registerThrowingListener(lifecycle, expected);
    WeakReference<RetainedLifecycle.OnClearedListener> siblingRef =
        registerCountingListener(lifecycle, new AtomicInteger());

    RuntimeException actual = assertThrows(RuntimeException.class, lifecycle::dispatchOnCleared);
    assertThat(actual).isSameInstanceAs(expected);

    GcFinalization.awaitClear(throwingRef);
    GcFinalization.awaitClear(siblingRef);

    // Keep lifecycle strongly reachable across GC and confirm it still rejects new listeners.
    assertThrows(IllegalStateException.class, () -> lifecycle.addOnClearedListener(() -> {}));
    assertThrows(IllegalStateException.class, () -> lifecycle.removeOnClearedListener(() -> {}));
  }

  @Test
  public void dispatchOnCleared_listenerCallingRemoveAndCatching_completesAndReleasesListeners() {
    RetainedLifecycleImpl lifecycle = new RetainedLifecycleImpl();
    AtomicInteger caughtIllegalStateCount = new AtomicInteger();
    AtomicInteger siblingCalls = new AtomicInteger();
    WeakReference<RetainedLifecycle.OnClearedListener> selfRemovingRef =
        registerSelfRemovingListener(lifecycle, caughtIllegalStateCount);
    WeakReference<RetainedLifecycle.OnClearedListener> siblingRef =
        registerCountingListener(lifecycle, siblingCalls);

    lifecycle.dispatchOnCleared();

    assertThat(caughtIllegalStateCount.get()).isEqualTo(1);
    assertThat(siblingCalls.get()).isEqualTo(1);

    GcFinalization.awaitClear(selfRemovingRef);
    GcFinalization.awaitClear(siblingRef);

    // Keep lifecycle strongly reachable across GC and confirm it rejects add/remove after dispatch.
    assertThrows(IllegalStateException.class, () -> lifecycle.addOnClearedListener(() -> {}));
    assertThrows(IllegalStateException.class, () -> lifecycle.removeOnClearedListener(() -> {}));
  }

  @Test
  public void dispatchOnCleared_listenerCallingAdd_throwsIllegalStateAndReleasesListeners() {
    RetainedLifecycleImpl lifecycle = new RetainedLifecycleImpl();
    WeakReference<RetainedLifecycle.OnClearedListener> addingRef =
        registerReentrantlyAddingListener(lifecycle);
    WeakReference<RetainedLifecycle.OnClearedListener> siblingRef =
        registerCountingListener(lifecycle, new AtomicInteger());

    assertThrows(IllegalStateException.class, lifecycle::dispatchOnCleared);

    GcFinalization.awaitClear(addingRef);
    GcFinalization.awaitClear(siblingRef);

    // Keep lifecycle strongly reachable across GC and confirm it rejects add/remove after dispatch.
    assertThrows(IllegalStateException.class, () -> lifecycle.addOnClearedListener(() -> {}));
    assertThrows(IllegalStateException.class, () -> lifecycle.removeOnClearedListener(() -> {}));
  }

  private static WeakReference<RetainedLifecycle.OnClearedListener> registerCountingListener(
      RetainedLifecycleImpl lifecycle, AtomicInteger calls) {
    RetainedLifecycle.OnClearedListener listener =
        new RetainedLifecycle.OnClearedListener() {
          @Override
          public void onCleared() {
            calls.incrementAndGet();
          }
        };
    lifecycle.addOnClearedListener(listener);
    return new WeakReference<>(listener);
  }

  private static WeakReference<RetainedLifecycle.OnClearedListener> registerThrowingListener(
      RetainedLifecycleImpl lifecycle, RuntimeException exception) {
    RetainedLifecycle.OnClearedListener listener =
        new RetainedLifecycle.OnClearedListener() {
          @Override
          public void onCleared() {
            throw exception;
          }
        };
    lifecycle.addOnClearedListener(listener);
    return new WeakReference<>(listener);
  }

  private static WeakReference<RetainedLifecycle.OnClearedListener> registerSelfRemovingListener(
      RetainedLifecycleImpl lifecycle, AtomicInteger caughtIllegalStateCount) {
    RetainedLifecycle.OnClearedListener listener =
        new RetainedLifecycle.OnClearedListener() {
          @Override
          public void onCleared() {
            RetainedLifecycle.OnClearedListener self = this;
            assertThrows(
                IllegalStateException.class, () -> lifecycle.removeOnClearedListener(self));
            caughtIllegalStateCount.incrementAndGet();
          }
        };
    lifecycle.addOnClearedListener(listener);
    return new WeakReference<>(listener);
  }

  private static WeakReference<RetainedLifecycle.OnClearedListener>
      registerReentrantlyAddingListener(RetainedLifecycleImpl lifecycle) {
    RetainedLifecycle.OnClearedListener listener =
        new RetainedLifecycle.OnClearedListener() {
          @Override
          public void onCleared() {
            lifecycle.addOnClearedListener(() -> {});
          }
        };
    lifecycle.addOnClearedListener(listener);
    return new WeakReference<>(listener);
  }
}
