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

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

class PyFlinkEnvBuilderTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldBuildVenvWhenPythonHomeIsProvided() throws Exception {
        String pythonHome = pythonHome();
        Assumptions.assumeTrue(!pythonHome.isBlank(), "set -Dpyflink.test.python.home to run the smoke test");

        Path archive = tempDir.resolve("venv.zip");
        PyFlinkEnvBuilder.BuildResult result =
            PyFlinkEnvBuilder.build(pythonHome, "", "", tempDir.resolve("build"), archive);

        assertThat(result.isSuccess()).as(String.join("\n", result.getLogs())).isTrue();
        assertThat(Files.isRegularFile(archive)).isTrue();
        assertThat(result.getLockFile()).isNotNull();
        assertThat(Files.isRegularFile(result.getLockFile())).isTrue();
        assertThat(VenvDependencyLock.read(result.getLockFile())).isNotEmpty();
    }

    @Test
    void shouldNotPublishArchiveWhenBuildIsCancelled() throws Exception {
        String pythonHome = pythonHome();
        Assumptions.assumeTrue(!pythonHome.isBlank(), "set -Dpyflink.test.python.home to run the smoke test");

        Path archive = tempDir.resolve("venv.zip");
        PyFlinkEnvBuilder.BuildHandle handle = new PyFlinkEnvBuilder.BuildHandle();
        handle.cancel();

        PyFlinkEnvBuilder.BuildResult result = PyFlinkEnvBuilder.build(
            pythonHome, "", "", tempDir.resolve("build"), archive, null, handle);

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getArchive()).isNull();
        assertThat(Files.exists(archive)).isFalse();
    }

    @Test
    void shouldRebuildAfterCancelledBuild() throws Exception {
        String pythonHome = pythonHome();
        Assumptions.assumeTrue(!pythonHome.isBlank(), "set -Dpyflink.test.python.home to run the smoke test");

        Path buildRoot = tempDir.resolve("build");
        Path archive = tempDir.resolve("venv.zip");
        PyFlinkEnvBuilder.BuildHandle handle = new PyFlinkEnvBuilder.BuildHandle();
        handle.cancel();
        PyFlinkEnvBuilder.build(pythonHome, "", "", buildRoot, archive, null, handle);

        PyFlinkEnvBuilder.BuildResult restarted =
            PyFlinkEnvBuilder.build(pythonHome, "", "", buildRoot, archive);

        assertThat(restarted.isSuccess()).as(String.join("\n", restarted.getLogs())).isTrue();
        assertThat(Files.isRegularFile(archive)).isTrue();
    }

    private static String pythonHome() {
        String configured = System.getProperty("pyflink.test.python.home", "");
        if (!configured.isBlank() && Files.isDirectory(Paths.get(configured))) {
            return configured;
        }
        return "";
    }
}
