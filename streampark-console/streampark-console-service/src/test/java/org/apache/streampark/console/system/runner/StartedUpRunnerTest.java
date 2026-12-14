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

package org.apache.streampark.console.system.runner;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StartedUpRunnerTest {

    @AfterEach
    void tearDown() {
        System.clearProperty(StartedUpRunner.SERVER_PORT_KEY);
    }

    @Test
    void shouldPreferThePortOfTheSpringEnvironment() {
        String port =
            StartedUpRunner.resolvePort(key -> "server.port".equals(key) ? " 10002 " : null);

        assertThat(port).isEqualTo("10002");
    }

    @Test
    void shouldFallBackToTheSystemProperty() {
        System.setProperty(StartedUpRunner.SERVER_PORT_KEY, "11000");

        assertThat(StartedUpRunner.resolvePort(key -> null)).isEqualTo("11000");
    }

    @Test
    void shouldFallBackToTheDefaultPort() {
        assertThat(StartedUpRunner.resolvePort(key -> null))
            .isEqualTo(StartedUpRunner.DEFAULT_SERVER_PORT);
    }

    @Test
    void shouldIgnoreAnEmptyPort() {
        System.setProperty(StartedUpRunner.SERVER_PORT_KEY, "11000");

        assertThat(StartedUpRunner.resolvePort(key -> "  ")).isEqualTo("11000");
    }

    @Test
    void shouldReportTheVersionOfTheRunningPackage() {
        String version = StartedUpRunner.resolveVersion();

        assertThat(version).isNotBlank();
        assertThat(version).isNotEqualTo("3.0.0");
    }
}
