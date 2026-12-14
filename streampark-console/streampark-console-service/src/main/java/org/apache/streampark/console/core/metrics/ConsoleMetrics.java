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

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * The runtime counters of the console.
 *
 * <p>The console stays a modular monolith, so the metrics are kept in the process instead of in an
 * additional monitoring stack. The registry tracks the submission latency, the failure rate, the
 * virtual environment build queue and the state of the connection pool. A scheduled reporter logs
 * the values, which makes a degradation visible in the log of a single active instance.
 */
public final class ConsoleMetrics {

    public static final String SUBMIT_LATENCY = "submit.latency";

    public static final String SUBMIT_SUCCESS = "submit.success";

    public static final String SUBMIT_FAILURE = "submit.failure";

    public static final String VENV_BUILD_LATENCY = "pyflink.build.latency";

    public static final String VENV_BUILD_FAILURE = "pyflink.build.failure";

    public static final String VENV_BUILD_RUNNING = "pyflink.build.running";

    private static final ConcurrentMap<String, AtomicLong> COUNTERS = new ConcurrentHashMap<>();

    private static final ConcurrentMap<String, Latency> LATENCIES = new ConcurrentHashMap<>();

    private static final ConcurrentMap<String, Supplier<Long>> GAUGES = new ConcurrentHashMap<>();

    private ConsoleMetrics() {
    }

    /** Increase a counter by one. */
    public static void increment(String name) {
        increment(name, 1L);
    }

    /** Increase a counter. */
    public static void increment(String name, long delta) {
        COUNTERS.computeIfAbsent(name, key -> new AtomicLong()).addAndGet(delta);
    }

    /** Record the duration of an operation in milliseconds. */
    public static void recordLatency(String name, long millis) {
        LATENCIES.computeIfAbsent(name, key -> new Latency()).record(millis);
    }

    /** Register a value that is read when the metrics are reported. */
    public static void registerGauge(String name, Supplier<Long> supplier) {
        GAUGES.put(name, supplier);
    }

    /** All current values, sorted by name. */
    public static Map<String, Long> snapshot() {
        Map<String, Long> values = new TreeMap<>();
        for (Map.Entry<String, AtomicLong> entry : COUNTERS.entrySet()) {
            values.put(entry.getKey(), entry.getValue().get());
        }
        for (Map.Entry<String, Latency> entry : LATENCIES.entrySet()) {
            Latency latency = entry.getValue();
            values.put(entry.getKey() + ".count", latency.count());
            values.put(entry.getKey() + ".total_ms", latency.total());
            values.put(entry.getKey() + ".max_ms", latency.max());
        }
        for (Map.Entry<String, Supplier<Long>> entry : GAUGES.entrySet()) {
            try {
                values.put(entry.getKey(), entry.getValue().get());
            } catch (RuntimeException e) {
                values.put(entry.getKey(), -1L);
            }
        }
        return values;
    }

    /** Drop all collected values, used by the tests. */
    public static void reset() {
        COUNTERS.clear();
        LATENCIES.clear();
        GAUGES.clear();
    }

    /** The count, the total and the maximum of a recorded duration. */
    private static final class Latency {

        private final AtomicLong count = new AtomicLong();

        private final AtomicLong total = new AtomicLong();

        private final AtomicLong max = new AtomicLong();

        void record(long millis) {
            count.incrementAndGet();
            total.addAndGet(millis);
            max.accumulateAndGet(millis, Math::max);
        }

        long count() {
            return count.get();
        }

        long total() {
            return total.get();
        }

        long max() {
            return max.get();
        }
    }
}
