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
import java.util.Map;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PyFlinkPackagingUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldPackagePythonSourcesIntoArchive() throws IOException {
        Path source = tempDir.resolve("job");
        Files.createDirectories(source.resolve("lib"));
        Files.writeString(source.resolve("main.py"), "print('hello')\n");
        Files.writeString(source.resolve("lib/util.py"), "VALUE = 1\n");

        Path archive = tempDir.resolve("dist/job.zip");
        PyFlinkPackagingUtils.createPythonArchive(source, archive);

        assertTrue(Files.isRegularFile(archive));
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            assertTrue(zip.getEntry("main.py") != null);
            assertTrue(zip.getEntry("lib/util.py") != null);
        }
    }

    @Test
    void shouldBuildSubmissionConfig() {
        Map<String, String> config =
            PyFlinkPackagingUtils.buildSubmissionConfig("hdfs:///apps/job.zip", "main.py", "/opt/python/bin/python3");
        assertEquals("hdfs:///apps/job.zip", config.get("python.files"));
        assertEquals("main.py", config.get("python.entrypoint"));
        assertEquals("/opt/python/bin/python3", config.get("python.executable"));
        assertEquals("/opt/python/bin/python3", config.get("python.client.executable"));
    }
}
