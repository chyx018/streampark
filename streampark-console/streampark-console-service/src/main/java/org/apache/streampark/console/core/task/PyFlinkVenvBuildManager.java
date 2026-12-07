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

package org.apache.streampark.console.core.task;

import org.apache.streampark.common.configuration.Workspace;
import org.apache.streampark.common.fs.FsOperator;
import org.apache.streampark.common.util.AssertUtils;
import org.apache.streampark.common.util.PyFlinkEnvBuilder;
import org.apache.streampark.common.util.PyFlinkEnvUtils;
import org.apache.streampark.console.core.request.flink.PyFlinkBuildRequest;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;

import java.io.BufferedWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs the managed PyFlink virtual environment build in the background. Installing apache-flink
 * takes far longer than an HTTP request may stay open, so the console starts a build here and polls
 * the published status instead.
 */
@Slf4j
@Component
public class PyFlinkVenvBuildManager {

    private static final int MAX_LOG_LINES = 5000;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "pyflink-venv-build");
        thread.setDaemon(true);
        return thread;
    });

    private final AtomicLong sequence = new AtomicLong();

    private final AtomicReference<BuildStatus> latest = new AtomicReference<>();

    private volatile PyFlinkEnvBuilder.BuildHandle activeHandle;

    /**
     * Queue a build of {@code Workspace.LOCAL.pythonVenv}. Concurrent builds are rejected because
     * every build publishes the same archive that running submissions read from.
     */
    public synchronized BuildStatus start(PyFlinkBuildRequest request) {
        BuildStatus previous = latest.get();
        AssertUtils.state(previous == null || !previous.isRunning(),
            "A PyFlink venv build is already running, wait until it finishes");
        BuildStatus status = new BuildStatus(sequence.incrementAndGet());
        status.attachLogFile(logFileFor(status.getId()));
        latest.set(status);
        executor.execute(() -> doBuild(status, request));
        return status;
    }

    /** Cancel the running build, if any. Returns whether a build was actually running. */
    public synchronized boolean cancel() {
        BuildStatus running = latest.get();
        PyFlinkEnvBuilder.BuildHandle handle = activeHandle;
        if (running == null || !running.isRunning() || handle == null || handle.isCancelled()) {
            return false;
        }
        running.append("Cancellation requested");
        handle.cancel();
        return true;
    }

    /** The running build, the most recent finished one, or null when nothing was built yet. */
    public BuildStatus latestStatus() {
        return latest.get();
    }

    private void doBuild(BuildStatus status, PyFlinkBuildRequest request) {
        PyFlinkEnvBuilder.BuildHandle handle = new PyFlinkEnvBuilder.BuildHandle();
        activeHandle = handle;
        try {
            PyFlinkEnvBuilder.BuildResult result = PyFlinkEnvBuilder.build(
                request.getPythonHome(),
                request.getRequirementsFile(),
                request.getPyflinkVersion(),
                resolveBuildRoot(request.getBuildDirectory()),
                Paths.get(Workspace.LOCAL.pythonVenv),
                status::append,
                handle);
            if (handle.isCancelled()) {
                status.append("Build cancelled");
                status.cancelled();
                return;
            }
            if (!result.isSuccess() || result.getArchive() == null) {
                status.complete(false);
                return;
            }
            status.archive(result.getArchive().toString());
            publish(status, result.getArchive());
            status.complete(true);
        } catch (Throwable t) {
            // Never leave a status RUNNING: the console would poll a dead build forever.
            log.warn("PyFlink venv build {} failed", status.getId(), t);
            status.append("Build failed: " + t);
            status.complete(false);
        } finally {
            activeHandle = null;
            status.closeLogFile();
        }
    }

    /**
     * Ship the archive to the remote workspace that YARN submissions read from. A failure is
     * reported on the status instead of failing the build, because the local archive still serves
     * deployments that share the console file system.
     */
    private void publish(BuildStatus status, Path localArchive) {
        String remote = Workspace.REMOTE.pythonVenv;
        status.beginPublish();
        status.append("Publishing archive to " + remote);
        try {
            if (remote.startsWith("file:")) {
                // A file:// remote workspace is a local directory; Hadoop would mis-prefix the
                // already qualified URI with the default file system.
                Path target = Paths.get(URI.create(remote));
                Files.createDirectories(target.getParent());
                Files.copy(localArchive, target, StandardCopyOption.REPLACE_EXISTING);
            } else {
                FsOperator.hdfs().mkdirsIfNotExists(Workspace.REMOTE.python);
                FsOperator.hdfs().upload(localArchive.toString(), remote, false, true);
            }
            status.published(remote);
            status.append("Archive published: " + remote);
        } catch (Throwable t) {
            log.warn("Failed to publish PyFlink venv archive to {}", remote, t);
            status.publishFailed(String.valueOf(t.getMessage()));
            status.append("Publishing failed: " + t.getMessage()
                + " (deployments that read the remote workspace need the archive there)");
        }
    }

    private static Path resolveBuildRoot(String buildDirectory) {
        String trimmed = buildDirectory == null ? "" : buildDirectory.trim();
        return trimmed.isEmpty()
            ? Paths.get(Workspace.LOCAL.python, "build")
            : Paths.get(trimmed);
    }

    /** Build logs outlive the console process, so the full output is also written to a file. */
    private static String logFileFor(long id) {
        try {
            Path directory = Paths.get(Workspace.LOG_LOCAL_PATH, "pyflink");
            Files.createDirectories(directory);
            return directory.resolve("build-" + id + ".log").toString();
        } catch (Exception e) {
            log.debug("Could not prepare the PyFlink build log directory", e);
            return null;
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    /** Progress of a single virtual environment build. */
    @Getter
    public static final class BuildStatus {

        /** Build state as seen by the console. */
        public enum State {
            RUNNING, SUCCESS, FAILED, CANCELLED
        }

        /** Publication state of the archive in the remote workspace. */
        public enum PublishState {
            NOT_STARTED, PUBLISHING, PUBLISHED, FAILED
        }

        private final long id;

        private final long startedAt = System.currentTimeMillis();

        /** Value to assign to python.executable for jobs using the produced archive. */
        private final String pythonExecutableHint = PyFlinkEnvUtils.submittedPythonExecutable();

        private final List<String> logs = Collections.synchronizedList(new ArrayList<>());

        private volatile State state = State.RUNNING;

        private volatile String archive;

        private volatile PublishState publishState = PublishState.NOT_STARTED;

        private volatile String remoteArchive;

        private volatile String publishError;

        private volatile String logFile;

        private volatile long finishedAt;

        private volatile boolean truncated;

        private BufferedWriter logWriter;

        private BuildStatus(long id) {
            this.id = id;
        }

        boolean isRunning() {
            return state == State.RUNNING;
        }

        void attachLogFile(String path) {
            logFile = path;
            if (path == null) {
                return;
            }
            try {
                logWriter = Files.newBufferedWriter(Paths.get(path), StandardCharsets.UTF_8);
            } catch (Exception e) {
                log.debug("Could not open the PyFlink build log file {}", path, e);
                logWriter = null;
            }
        }

        void closeLogFile() {
            BufferedWriter writer = logWriter;
            logWriter = null;
            if (writer != null) {
                try {
                    writer.close();
                } catch (Exception e) {
                    log.debug("Could not close the PyFlink build log file", e);
                }
            }
        }

        void append(String line) {
            synchronized (logs) {
                logs.add(line);
                if (logs.size() > MAX_LOG_LINES) {
                    logs.remove(0);
                    truncated = true;
                }
                BufferedWriter writer = logWriter;
                if (writer != null) {
                    try {
                        writer.write(line);
                        writer.newLine();
                        writer.flush();
                    } catch (Exception e) {
                        logWriter = null;
                    }
                }
            }
        }

        /** Copy of the log, as Jackson must not iterate while the build thread is appending. */
        public List<String> getLogs() {
            synchronized (logs) {
                return new ArrayList<>(logs);
            }
        }

        void archive(String localArchive) {
            archive = localArchive;
        }

        void beginPublish() {
            publishState = PublishState.PUBLISHING;
        }

        void published(String remotePath) {
            remoteArchive = remotePath;
            publishState = PublishState.PUBLISHED;
        }

        void publishFailed(String reason) {
            publishError = reason;
            publishState = PublishState.FAILED;
        }

        void complete(boolean success) {
            state = success ? State.SUCCESS : State.FAILED;
            finishedAt = System.currentTimeMillis();
        }

        void cancelled() {
            state = State.CANCELLED;
            finishedAt = System.currentTimeMillis();
        }
    }
}
