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

package org.apache.streampark.console.core.runner;

import org.apache.streampark.common.configuration.ConfigException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuickStartRunnerArgumentsTest {

    @Test
    void ignoresBootProperties() {
        assertThat(QuickStartRunner.quickStartOptions(new DefaultApplicationArguments(
            "--server.port=0", "--spring.sql.init.mode=never", "--debug"))).isNull();
    }

    @Test
    void keepsRepeatedQuickStartPairs() {
        assertThat(QuickStartRunner.quickStartOptions(new DefaultApplicationArguments(
            "--quickstart", "flink_name=test", "--server.port=0", "--quickstart", "flink_home=/tmp/flink")))
                .containsEntry("flink_name", "test").containsEntry("flink_home", "/tmp/flink");
    }

    @Test
    void rejectsMissingValue() {
        assertThatThrownBy(() -> QuickStartRunner.quickStartOptions(new DefaultApplicationArguments(
            "--quickstart", "--server.port=0"))).isInstanceOf(ConfigException.class);
    }
}
