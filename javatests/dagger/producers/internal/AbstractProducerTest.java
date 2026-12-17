/*
 * Copyright (C) 2014 The Dagger Authors.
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

package dagger.producers.internal;

import static com.google.common.truth.Truth.assertThat;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.assertThrows;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.SettableFuture;
import dagger.producers.Producer;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

/**
 * Tests {@link AbstractProducer}.
 */
@RunWith(JUnit4.class)
public class AbstractProducerTest {
  @Test
  @SuppressWarnings("CheckReturnValue")
  public void get_nullPointerException() {
    Producer<Object> producer = new DelegateProducer<>(null);
    assertThrows(NullPointerException.class, () -> producer.get());
  }

  @Test public void get() throws Exception {
    Producer<Integer> producer =
        new AbstractProducer<Integer>() {
          int i = 0;

          @Override
          public ListenableFuture<Integer> compute() {
            return Futures.immediateFuture(i++);
          }
        };
    assertThat(producer.get().get()).isEqualTo(0);
    assertThat(producer.get().get()).isEqualTo(0);
    assertThat(producer.get().get()).isEqualTo(0);
  }

  @Test
  public void newDependencyView_concurrentCompletionAndCancel() throws Exception {
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      CyclicBarrier barrier = new CyclicBarrier(2);
      for (int i = 0; i < 200; i++) {
        int expectedValue = i;
        SettableFuture<Integer> delegate = SettableFuture.create();
        AbstractProducer<Integer> producer = new DelegateProducer<>(delegate);
        ListenableFuture<Integer> viewFuture = producer.newDependencyView().get();

        Future<Boolean> setResult =
            executor.submit(() -> {
              barrier.await(10, SECONDS);
              return delegate.set(expectedValue);
            });
        Future<Boolean> cancelResult =
            executor.submit(() -> {
              barrier.await(10, SECONDS);
              return viewFuture.cancel(false);
            });

        assertThat(setResult.get(10, SECONDS)).isTrue();
        boolean cancelled = cancelResult.get(10, SECONDS);
        assertThat(viewFuture.isDone()).isTrue();
        if (cancelled) {
          assertThat(viewFuture.isCancelled()).isTrue();
        } else {
          assertThat(viewFuture.get()).isEqualTo(expectedValue);
        }
        assertThat(producer.get().get()).isEqualTo(expectedValue);
      }
    } finally {
      executor.shutdownNow();
    }
  }

  static final class DelegateProducer<T> extends AbstractProducer<T> {
    private final ListenableFuture<T> delegate;

    DelegateProducer(ListenableFuture<T> delegate) {
      this.delegate = delegate;
    }

    @Override
    public ListenableFuture<T> compute() {
      return delegate;
    }
  }
}
