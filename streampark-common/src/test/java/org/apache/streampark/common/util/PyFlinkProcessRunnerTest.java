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

package org.apache.streampark.common.util;

import org.apache.commons.lang3.SystemUtils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class PyFlinkProcessRunnerTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldIsolateEnvironmentFromConsole() {
        Map<String, String> environment = PyFlinkProcessRunner.isolatedEnvironment(tempDir);

        assertThat(environment).containsEntry("HOME", tempDir.resolve(".home").toString());
        assertThat(environment).containsEntry("PIP_CACHE_DIR", tempDir.resolve(".pip-cache").toString());
        assertThat(environment).containsEntry("PYTHONNOUSERSITE", "1");
        assertThat(environment).containsEntry("PIP_NO_INPUT", "1");
        assertThat(environment).doesNotContainKeys("PYTHONHOME", "PYTHONPATH", "VIRTUAL_ENV");
    }

    @Test
    void shouldRunCommandAndCollectOutput() throws Exception {
        Map<String, String> environment = PyFlinkProcessRunner.isolatedEnvironment(tempDir);
        PyFlinkProcessRunner.prepareEnvironment(tempDir);

        PyFlinkProcessRunner.Result result = PyFlinkProcessRunner.run(
            echoCommand("streampark"), tempDir, environment, null, null, 1);

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getOutput()).contains("streampark");
    }

    @Test
    void shouldCancelRunningCommand() throws Exception {
        Map<String, String> environment = PyFlinkProcessRunner.isolatedEnvironment(tempDir);
        PyFlinkEnvBuilder.BuildHandle handle = new PyFlinkEnvBuilder.BuildHandle();

        Thread canceller = new Thread(() -> {
            sleep(300);
            handle.cancel();
        });
        canceller.start();
        long started = System.nanoTime();
        PyFlinkProcessRunner.Result result = PyFlinkProcessRunner.run(
            sleepCommand(60), tempDir, environment, null, handle, 5);
        canceller.join();

        assertThat(result.isCancelled()).isTrue();
        assertThat(result.isSuccess()).isFalse();
        assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started)).isLessThan(30);
    }

    @Test
    void shouldRestartAfterCancelledCommand() throws Exception {
        Map<String, String> environment = PyFlinkProcessRunner.isolatedEnvironment(tempDir);
        PyFlinkEnvBuilder.BuildHandle handle = new PyFlinkEnvBuilder.BuildHandle();
        handle.cancel();

        PyFlinkProcessRunner.Result result = PyFlinkProcessRunner.run(
            echoCommand("restarted"), tempDir, environment, null, handle, 1);

        assertThat(result.isCancelled()).isTrue();
        PyFlinkProcessRunner.Result restarted = PyFlinkProcessRunner.run(
            echoCommand("restarted"), tempDir, environment, null, new PyFlinkEnvBuilder.BuildHandle(), 1);
        assertThat(restarted.isSuccess()).isTrue();
        assertThat(restarted.getOutput()).contains("restarted");
    }

    @Test
    void shouldStopCommandOnTimeout() throws Exception {
        Map<String, String> environment = PyFlinkProcessRunner.isolatedEnvironment(tempDir);

        PyFlinkProcessRunner.Result result = PyFlinkProcessRunner.run(
            sleepCommand(60), tempDir, environment, null, null, 0);

        assertThat(result.isTimedOut()).isTrue();
        assertThat(result.isSuccess()).isFalse();
    }

    private static List<String> echoCommand(String text) {
        if (SystemUtils.IS_OS_WINDOWS) {
            return List.of("cmd", "/c", "echo " + text);
        }
        return List.of("sh", "-c", "echo " + text);
    }

    private static List<String> sleepCommand(int seconds) {
        if (SystemUtils.IS_OS_WINDOWS) {
            return List.of("powershell", "-NoProfile", "-Command", "Start-Sleep -Seconds " + seconds);
        }
        return List.of("sh", "-c", "sleep " + seconds);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
