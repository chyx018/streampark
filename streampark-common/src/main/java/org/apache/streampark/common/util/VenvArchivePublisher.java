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
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Publishes a PyFlink virtual environment archive to a local workspace.
 *
 * <p>The archive is replaced atomically, so a reader never observes a partially written file. The
 * previous archive is kept as a history entry before the replacement, which makes a failed
 * publish recoverable: the live archive of the running deployment stays usable.
 */
public final class VenvArchivePublisher {

    private VenvArchivePublisher() {
    }

    /**
     * Replace the live archive with a newly built one.
     *
     * @param target the live archive
     * @param localArchive the archive of the current build
     * @param buildId the id of the current build, used to name the history entry
     */
    public static void publishLocal(Path target, Path localArchive, long buildId) throws IOException {
        Files.createDirectories(target.getParent());
        snapshotLocal(target, buildId);
        Path temp = Files.createTempFile(target.getParent(), "venv-", ".zip.tmp");
        try {
            Files.copy(localArchive, temp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Keep the current archive as a history entry and return the history file. */
    public static Path snapshotLocal(Path target, long buildId) throws IOException {
        if (!Files.exists(target)) {
            return null;
        }
        Path history = target.resolveSibling(VenvArchiveVersions.historyName(buildId));
        Files.copy(target, history, StandardCopyOption.REPLACE_EXISTING);
        return history;
    }

    /** Delete the history entries beyond the retention limit and return the deleted names. */
    public static List<String> pruneLocal(Path directory, int keep) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (java.util.stream.Stream<Path> paths = Files.list(directory)) {
            paths.filter(Files::isRegularFile)
                .forEach(path -> names.add(path.getFileName().toString()));
        }
        List<String> expired = VenvArchiveVersions.expired(names, keep);
        for (String name : expired) {
            Files.deleteIfExists(directory.resolve(name));
        }
        return expired;
    }
}
