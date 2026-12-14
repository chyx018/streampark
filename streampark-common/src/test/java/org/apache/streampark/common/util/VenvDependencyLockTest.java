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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VenvDependencyLockTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldParsePinnedRequirements() {
        List<String> requirements = VenvDependencyLock.parse(
            "# comment\n"
                + "apache-flink==1.20.1\n"
                + "numpy==2.1.0\n"
                + "pip==24.3.1\n"
                + "unpinned-package\n"
                + "-e .\n");

        assertThat(requirements).containsExactly("apache-flink==1.20.1", "numpy==2.1.0", "pip==24.3.1");
    }

    @Test
    void shouldKeepLastVersionOfDuplicatedPackage() {
        List<String> requirements = VenvDependencyLock.parse("numpy==1.0.0\nnumpy==2.0.0\n");

        assertThat(requirements).containsExactly("numpy==2.0.0");
    }

    @Test
    void shouldWriteLockFile() throws IOException {
        Path lockFile = VenvDependencyLock.write(tempDir, "apache-flink==1.20.1\nnumpy==2.1.0\n");

        assertThat(lockFile.getFileName().toString()).isEqualTo(VenvDependencyLock.LOCK_FILE_NAME);
        assertThat(Files.readString(lockFile)).isEqualTo("apache-flink==1.20.1\nnumpy==2.1.0\n");
        assertThat(VenvDependencyLock.read(lockFile)).hasSize(2);
    }

    @Test
    void shouldDetectChangedDependencies() throws IOException {
        Path lockFile = VenvDependencyLock.write(tempDir, "apache-flink==1.20.1\n");

        assertThat(VenvDependencyLock.matches(lockFile, "apache-flink==1.20.1\n")).isTrue();
        assertThat(VenvDependencyLock.matches(lockFile, "apache-flink==1.20.2\n")).isFalse();
        assertThat(VenvDependencyLock.matches(tempDir.resolve("missing.lock"), "apache-flink==1.20.1\n"))
            .isFalse();
    }
}
