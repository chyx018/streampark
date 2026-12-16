/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements. See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.streampark.console.core.util;

import org.apache.streampark.common.fs.FsOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApplicationBuildPipelineUtilsTest {

    @TempDir
    Path root;

    @Test
    void createsMissingTeamDirectory() throws IOException {
        Path dir = root.resolve("uploads/1");
        upload(dir);
        assertThat(Files.readString(dir.resolve("job.jar"))).isEqualTo("new");
    }

    @Test
    void preservesOtherTeamArtifacts() throws IOException {
        Path dir = Files.createDirectories(root.resolve("uploads/1"));
        Path other = Files.writeString(dir.resolve("other.jar"), "old");
        upload(dir);
        assertThat(Files.readString(other)).isEqualTo("old");
        assertThat(Files.readString(dir.resolve("job.jar"))).isEqualTo("new");
    }

    @Test
    void rejectsFileAtTeamDirectory() throws IOException {
        Path dir = Files.writeString(root.resolve("1"), "original");
        assertThatThrownBy(() -> upload(dir)).isInstanceOf(IllegalStateException.class);
        assertThat(Files.readString(dir)).isEqualTo("original");
    }

    private void upload(Path dir) throws IOException {
        Path jar = Files.writeString(root.resolve("job.jar"), "new");
        ApplicationBuildPipelineUtils.checkOrElseUploadJar(
            FsOperator.lfs(), jar.toFile(), dir.resolve("job.jar").toString(), dir.toString());
    }
}
