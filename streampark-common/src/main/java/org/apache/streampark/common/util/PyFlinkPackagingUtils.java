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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Packaging helpers for PyFlink jobs. */
public final class PyFlinkPackagingUtils {

    private PyFlinkPackagingUtils() {
    }

    /**
     * Package every regular file under the source directory into a zip archive, preserving relative
     * paths. The archive is created atomically at the target path.
     */
    public static Path createPythonArchive(Path sourceDirectory, Path targetArchive) throws IOException {
        if (sourceDirectory == null || !Files.isDirectory(sourceDirectory)) {
            throw new IllegalArgumentException("sourceDirectory must be an existing directory");
        }
        if (targetArchive == null) {
            throw new IllegalArgumentException("targetArchive must not be null");
        }
        Path parent = targetArchive.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path absoluteArchive = targetArchive.toAbsolutePath();
        try (OutputStream output = Files.newOutputStream(targetArchive);
             ZipOutputStream zip = new ZipOutputStream(output);
             java.util.stream.Stream<Path> paths = Files.walk(sourceDirectory)) {
            paths.filter(Files::isRegularFile)
                .filter(path -> !path.toAbsolutePath().equals(absoluteArchive))
                .forEach(path -> addEntry(zip, sourceDirectory, path));
        }
        return targetArchive;
    }

    /** Build the Flink configuration entries required to submit a packaged PyFlink job. */
    public static Map<String, String> buildSubmissionConfig(
                                                             String archiveUri,
                                                             String entryScript,
                                                             String pythonExecutable) {
        Map<String, String> config = new LinkedHashMap<>();
        if (archiveUri != null && !archiveUri.trim().isEmpty()) {
            config.put("python.files", archiveUri.trim());
        }
        if (entryScript != null && !entryScript.trim().isEmpty()) {
            config.put("python.entrypoint", entryScript.trim());
        }
        if (pythonExecutable != null && !pythonExecutable.trim().isEmpty()) {
            config.put("python.executable", pythonExecutable.trim());
            config.put("python.client.executable", pythonExecutable.trim());
        }
        return config;
    }

    private static void addEntry(ZipOutputStream zip, Path root, Path file) {
        try {
            String name = root.relativize(file).toString().replace('\\', '/');
            zip.putNextEntry(new ZipEntry(name));
            Files.copy(file, zip);
            zip.closeEntry();
        } catch (IOException e) {
            throw new IllegalStateException("failed to add " + file + " to PyFlink archive", e);
        }
    }
}
