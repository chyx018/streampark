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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The dependency lock of a PyFlink virtual environment.
 *
 * <p>A lock records the exact versions that were installed into a virtual environment. It makes a
 * rebuild reproducible and lets a restarted build detect that the environment it found on disk was
 * built from different versions.
 */
public final class VenvDependencyLock {

    public static final String LOCK_FILE_NAME = "requirements.lock";

    private VenvDependencyLock() {
    }

    /**
     * Parse the output of {@code pip freeze} into pinned requirements. Comments and unpinned
     * entries are dropped, duplicated names keep their last occurrence.
     */
    public static List<String> parse(String freezeOutput) {
        Map<String, String> pinned = new LinkedHashMap<>();
        if (freezeOutput == null) {
            return List.of();
        }
        for (String raw : freezeOutput.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("-")) {
                continue;
            }
            int separator = line.indexOf("==");
            if (separator <= 0) {
                continue;
            }
            String name = line.substring(0, separator).trim();
            String version = line.substring(separator + 2).trim();
            if (name.isEmpty() || version.isEmpty()) {
                continue;
            }
            pinned.put(name.toLowerCase(Locale.ROOT), name + "==" + version);
        }
        List<String> result = new ArrayList<>(pinned.values());
        result.sort(String::compareToIgnoreCase);
        return List.copyOf(result);
    }

    /** Render pinned requirements into the content of a lock file. */
    public static String render(List<String> requirements) {
        StringBuilder content = new StringBuilder();
        for (String requirement : requirements) {
            content.append(requirement).append('\n');
        }
        return content.toString();
    }

    /** Write the lock of the given freeze output into a directory and return the lock file. */
    public static Path write(Path directory, String freezeOutput) throws IOException {
        Files.createDirectories(directory);
        Path lockFile = directory.resolve(LOCK_FILE_NAME);
        Files.write(lockFile, render(parse(freezeOutput)).getBytes(StandardCharsets.UTF_8));
        return lockFile;
    }

    /** Read the pinned requirements of a lock file. */
    public static List<String> read(Path lockFile) throws IOException {
        if (lockFile == null || !Files.isRegularFile(lockFile)) {
            return List.of();
        }
        return parse(Files.readString(lockFile, StandardCharsets.UTF_8));
    }

    /**
     * Compare a lock file with the packages of a virtual environment. A different result means the
     * environment on disk was built from other versions and cannot be reused.
     */
    public static boolean matches(Path lockFile, String freezeOutput) {
        if (lockFile == null || !Files.isRegularFile(lockFile)) {
            return false;
        }
        try {
            return read(lockFile).equals(parse(freezeOutput));
        } catch (IOException e) {
            return false;
        }
    }
}
