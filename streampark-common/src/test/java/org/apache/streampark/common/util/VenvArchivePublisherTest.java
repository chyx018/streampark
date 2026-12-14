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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VenvArchivePublisherTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldReplaceLiveArchiveAndKeepHistory() throws IOException {
        Path target = tempDir.resolve("venv.zip");
        Files.writeString(target, "old");
        Path source = tempDir.resolve("new.zip");
        Files.writeString(source, "new");

        VenvArchivePublisher.publishLocal(target, source, 7L);

        assertThat(Files.readString(target)).isEqualTo("new");
        assertThat(Files.readString(tempDir.resolve("venv-7.zip"))).isEqualTo("old");
    }

    @Test
    void shouldKeepLiveArchiveWhenPublishFails() throws IOException {
        Path target = tempDir.resolve("venv.zip");
        Files.writeString(target, "old");

        assertThatThrownBy(() -> VenvArchivePublisher.publishLocal(target, tempDir.resolve("missing.zip"), 8L))
            .isInstanceOf(IOException.class);

        assertThat(Files.readString(target)).isEqualTo("old");
    }

    @Test
    void shouldPruneHistoryBeyondRetention() throws IOException {
        Files.writeString(tempDir.resolve("venv-1.zip"), "1");
        Files.writeString(tempDir.resolve("venv-2.zip"), "2");
        Files.writeString(tempDir.resolve("venv-3.zip"), "3");
        Files.writeString(tempDir.resolve("venv-4.zip"), "4");
        Files.writeString(tempDir.resolve("venv.zip"), "live");

        List<String> expired = VenvArchivePublisher.pruneLocal(tempDir, 2);

        assertThat(expired).containsExactlyInAnyOrder("venv-1.zip", "venv-2.zip");
        assertThat(Files.exists(tempDir.resolve("venv.zip"))).isTrue();
        assertThat(Files.exists(tempDir.resolve("venv-3.zip"))).isTrue();
        assertThat(Files.exists(tempDir.resolve("venv-4.zip"))).isTrue();
    }
}
