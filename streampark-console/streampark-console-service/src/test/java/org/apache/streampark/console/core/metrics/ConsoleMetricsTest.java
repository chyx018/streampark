/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.streampark.console.core.metrics;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ConsoleMetricsTest {

    @AfterEach
    void tearDown() {
        ConsoleMetrics.reset();
    }

    @Test
    void shouldCountEvents() {
        ConsoleMetrics.increment(ConsoleMetrics.SUBMIT_SUCCESS);
        ConsoleMetrics.increment(ConsoleMetrics.SUBMIT_SUCCESS);
        ConsoleMetrics.increment(ConsoleMetrics.SUBMIT_FAILURE);

        Map<String, Long> metrics = ConsoleMetrics.snapshot();

        assertThat(metrics).containsEntry(ConsoleMetrics.SUBMIT_SUCCESS, 2L);
        assertThat(metrics).containsEntry(ConsoleMetrics.SUBMIT_FAILURE, 1L);
    }

    @Test
    void shouldTrackLatency() {
        ConsoleMetrics.recordLatency(ConsoleMetrics.SUBMIT_LATENCY, 100);
        ConsoleMetrics.recordLatency(ConsoleMetrics.SUBMIT_LATENCY, 300);

        Map<String, Long> metrics = ConsoleMetrics.snapshot();

        assertThat(metrics).containsEntry(ConsoleMetrics.SUBMIT_LATENCY + ".count", 2L);
        assertThat(metrics).containsEntry(ConsoleMetrics.SUBMIT_LATENCY + ".total_ms", 400L);
        assertThat(metrics).containsEntry(ConsoleMetrics.SUBMIT_LATENCY + ".max_ms", 300L);
    }

    @Test
    void shouldReadGaugeOnSnapshot() {
        AtomicInteger value = new AtomicInteger(3);
        ConsoleMetrics.registerGauge("db.pool.active", () -> (long) value.get());

        assertThat(ConsoleMetrics.snapshot()).containsEntry("db.pool.active", 3L);

        value.set(7);
        assertThat(ConsoleMetrics.snapshot()).containsEntry("db.pool.active", 7L);
    }

    @Test
    void shouldSurviveFailingGauge() {
        ConsoleMetrics.registerGauge("broken", () -> {
            throw new IllegalStateException("no data source");
        });

        assertThat(ConsoleMetrics.snapshot()).containsEntry("broken", -1L);
    }
}
