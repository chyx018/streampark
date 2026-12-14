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
import org.apache.streampark.common.util.HdfsUtils;
import org.apache.streampark.common.util.PyFlinkEnvBuilder;
import org.apache.streampark.common.util.PyFlinkEnvUtils;
import org.apache.streampark.common.util.VenvArchivePublisher;
import org.apache.streampark.common.util.VenvArchiveVersions;
import org.apache.streampark.common.util.VenvDependencyLock;
import org.apache.streampark.console.core.metrics.ConsoleMetrics;
import org.apache.streampark.console.core.request.flink.PyFlinkBuildRequest;

import jakarta.annotation.PreDestroy;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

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

    private final AtomicReference<PyFlinkEnvBuilder.BuildHandle> activeHandle = new AtomicReference<>();

    /**
     * Queue a build of {@code Workspace.LOCAL.pythonVenv}. Concurrent builds are rejected because
     * every build publishes the same archive that running submissions read from.
     */
    public synchronized BuildStatus start(PyFlinkBuildRequest request) {
        validateRequest(request);
        BuildStatus previous = latest.get();
        AssertUtils.state(previous == null || !previous.isRunning(),
            "A PyFlink venv build is already running, wait until it finishes");
        BuildStatus status = new BuildStatus(sequence.incrementAndGet());
        status.attachLogFile(logFileFor(status.getId()));
        // Register the handle before submitting the task so a cancel() immediately after start()
        // can never see a null handle and silently return false while the build keeps running.
        PyFlinkEnvBuilder.BuildHandle handle = new PyFlinkEnvBuilder.BuildHandle();
        activeHandle.set(handle);
        registerRunningGauge();
        latest.set(status);
        try {
            executor.execute(() -> doBuild(status, request, handle));
        } catch (RuntimeException e) {
            activeHandle.compareAndSet(handle, null);
            status.complete(false);
            throw e;
        }
        return status;
    }

    /** Cancel the running build, if any. Returns whether a build was actually running. */
    public synchronized boolean cancel() {
        BuildStatus running = latest.get();
        PyFlinkEnvBuilder.BuildHandle handle = activeHandle.get();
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

    /** Expose the state of the build queue, a single build runs at a time. */
    private void registerRunningGauge() {
        ConsoleMetrics.registerGauge(ConsoleMetrics.VENV_BUILD_RUNNING, () -> {
            BuildStatus status = latest.get();
            return status != null && status.isRunning() ? 1L : 0L;
        });
    }

    private void doBuild(BuildStatus status, PyFlinkBuildRequest request,
                         PyFlinkEnvBuilder.BuildHandle handle) {
        long started = System.nanoTime();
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
            if (result.getLockFile() != null) {
                status.lock(result.getLockFile().toString());
            }
            publish(status, result.getArchive(), result.getLockFile());
            status.complete(true);
        } catch (Throwable t) {
            // Never leave a status RUNNING: the console would poll a dead build forever.
            log.warn("PyFlink venv build {} failed", status.getId(), t);
            status.append("Build failed: " + t);
            status.complete(false);
            ConsoleMetrics.increment(ConsoleMetrics.VENV_BUILD_FAILURE);
        } finally {
            ConsoleMetrics.recordLatency(ConsoleMetrics.VENV_BUILD_LATENCY,
                (System.nanoTime() - started) / 1_000_000L);
            // Only clear our own handle; a queued rebuild may have replaced it already.
            activeHandle.compareAndSet(handle, null);
            status.closeLogFile();
        }
    }

    /**
     * Ship the archive to the remote workspace that YARN submissions read from. A failure is
     * reported on the status instead of failing the build, because the local archive still serves
     * deployments that share the console file system.
     */
    private void publish(BuildStatus status, Path localArchive, Path lockFile) {
        String remote = Workspace.REMOTE.pythonVenv;
        status.beginPublish();
        status.append("Publishing archive to " + remote);
        try {
            if (remote.startsWith("file:")) {
                // A file:// remote workspace is a local directory; Hadoop would mis-prefix the
                // already qualified URI with the default file system. Write to a temp file in the
                // same directory and atomically replace the target so readers never observe a
                // partially written archive.
                Path target = Paths.get(URI.create(remote));
                Files.createDirectories(target.getParent());
                snapshotLocalPrevious(target, status.getId());
                VenvArchivePublisher.publishLocal(target, localArchive, status.getId());
                publishLocalLock(target, lockFile);
                VenvArchivePublisher.pruneLocal(target.getParent(), VenvArchiveVersions.DEFAULT_KEEP);
            } else {
                FsOperator hdfs = FsOperator.hdfs();
                hdfs.mkdirsIfNotExists(Workspace.REMOTE.python);
                snapshotHdfsPrevious(hdfs, remote, status.getId());
                String temp = remote + ".tmp-" + java.util.UUID.randomUUID();
                try {
                    hdfs.upload(localArchive.toString(), temp, false, false);
                    FsOperator.replaceHdfsAtomic(temp, remote);
                } catch (Exception failure) {
                    try {
                        if (hdfs.exists(temp)) {
                            hdfs.delete(temp);
                        }
                    } catch (Exception cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                    throw failure;
                }
                publishHdfsLock(hdfs, lockFile);
                pruneHdfsHistory(hdfs);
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

    /** Best-effort snapshot of the live local archive before an atomic replacement. */
    private void snapshotLocalPrevious(Path target, long buildId) {
        if (!Files.exists(target)) {
            return;
        }
        try {
            Path history = target.resolveSibling(VenvArchiveVersions.historyName(buildId));
            Files.copy(target, history, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            log.warn("Failed to snapshot previous local venv archive next to {}", target, e);
        }
    }

    /** Best-effort snapshot of the live HDFS archive before an atomic replacement. */
    private void snapshotHdfsPrevious(FsOperator hdfs, String remote, long buildId) {
        if (!hdfs.exists(remote)) {
            return;
        }
        try {
            String history = Workspace.REMOTE.python + "/" + VenvArchiveVersions.historyName(buildId);
            hdfs.copy(remote, history, false, true);
        } catch (Exception e) {
            log.warn("Failed to snapshot previous HDFS venv archive at {}", remote, e);
        }
    }

    /** Remove local history beyond the retention limit; never touch the live archive. */
    private void pruneLocalHistory(Path directory) {
        try {
            VenvArchivePublisher.pruneLocal(directory, VenvArchiveVersions.DEFAULT_KEEP);
        } catch (Exception e) {
            log.warn("Failed to prune local venv history in {}", directory, e);
        }
    }

    /** Publish the dependency lock next to the local archive so a rebuild can be reproduced. */
    private void publishLocalLock(Path target, Path lockFile) {
        if (lockFile == null || !Files.isRegularFile(lockFile)) {
            return;
        }
        try {
            Path published = target.resolveSibling(VenvDependencyLock.LOCK_FILE_NAME);
            Files.copy(lockFile, published, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            log.warn("Failed to publish the local venv dependency lock", e);
        }
    }

    /** Publish the dependency lock next to the HDFS archive so a rebuild can be reproduced. */
    private void publishHdfsLock(FsOperator hdfs, Path lockFile) {
        if (lockFile == null || !Files.isRegularFile(lockFile)) {
            return;
        }
        try {
            hdfs.upload(lockFile.toString(),
                Workspace.REMOTE.python + "/" + VenvDependencyLock.LOCK_FILE_NAME, false, true);
        } catch (Exception e) {
            log.warn("Failed to publish the HDFS venv dependency lock", e);
        }
    }

    /** Remove HDFS history beyond the retention limit; never touch the live archive. */
    private void pruneHdfsHistory(FsOperator hdfs) {
        try {
            List<String> names = new ArrayList<>();
            for (org.apache.hadoop.fs.FileStatus file : HdfsUtils.list(Workspace.REMOTE.python)) {
                names.add(file.getPath().getName());
            }
            for (String name : VenvArchiveVersions.expired(names, VenvArchiveVersions.DEFAULT_KEEP)) {
                try {
                    hdfs.delete(Workspace.REMOTE.python + "/" + name);
                } catch (Exception e) {
                    log.warn("Failed to delete old HDFS venv archive {}", name, e);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to prune HDFS venv history in {}", Workspace.REMOTE.python, e);
        }
    }

    /**
     * Reject paths that would let a {@code pyflink:build} user execute an arbitrary binary, read an
     * arbitrary file through pip errors, or write a venv to an arbitrary directory. Paths are
     * resolved to their real location (symlinks included) and checked against the workspace roots
     * before any command is built.
     */
    private static void validateRequest(PyFlinkBuildRequest request) {
        Path workspaceRoot = realRoot(Workspace.LOCAL.root, "workspace root");
        Path pythonRoot = realRoot(Workspace.LOCAL.python, "python workspace root");

        validatePythonHome(request.getPythonHome());
        validateInside("requirementsFile", request.getRequirementsFile(), workspaceRoot, true);
        validateBuildDirectory(request.getBuildDirectory(), pythonRoot);
    }

    /** The interpreter must really exist and live under the declared python home. */
    private static void validatePythonHome(String pythonHome) {
        if (pythonHome == null || pythonHome.trim().isEmpty()) {
            throw new IllegalArgumentException("pythonHome must not be blank");
        }
        String home = pythonHome.trim();
        if (home.contains("..")) {
            throw new IllegalArgumentException("invalid pythonHome: " + home);
        }
        Path homeReal;
        try {
            homeReal = Paths.get(home).toRealPath();
        } catch (Exception e) {
            throw new IllegalArgumentException("pythonHome does not exist: " + home);
        }
        if (!Files.isDirectory(homeReal)) {
            throw new IllegalArgumentException("pythonHome is not a directory: " + home);
        }
        Path executable = Paths.get(PyFlinkEnvUtils.resolvePythonExecutable(home));
        Path executableReal;
        try {
            executableReal = executable.toRealPath();
        } catch (Exception e) {
            throw new IllegalArgumentException(
                "No usable python interpreter under pythonHome: " + home);
        }
        if (!Files.isExecutable(executableReal) || !executableReal.startsWith(homeReal)) {
            throw new IllegalArgumentException(
                "python interpreter must be an executable inside pythonHome: " + home);
        }
    }

    /** A user supplied file must exist and stay under {@code allowedRoot}. */
    private static void validateInside(String name, String value, Path allowedRoot, boolean mustExist) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        String trimmed = value.trim();
        if (trimmed.contains("..")) {
            throw new IllegalArgumentException("invalid " + name + ": " + trimmed);
        }
        try {
            Path real = Paths.get(trimmed).toRealPath();
            if (!real.startsWith(allowedRoot)) {
                throw new IllegalArgumentException(name + " must be inside " + allowedRoot);
            }
            if (mustExist && !Files.isRegularFile(real)) {
                throw new IllegalArgumentException(name + " is not a regular file: " + trimmed);
            }
        } catch (java.io.IOException e) {
            if (mustExist) {
                throw new IllegalArgumentException(name + " does not exist: " + trimmed);
            }
            // For non-mandatory paths, fall back to a normalized absolute path check.
            Path normalized = Paths.get(trimmed).toAbsolutePath().normalize();
            if (!normalized.startsWith(allowedRoot)) {
                throw new IllegalArgumentException(name + " must be inside " + allowedRoot);
            }
        }
    }

    private static void validateBuildDirectory(String buildDirectory, Path pythonRoot) {
        if (buildDirectory == null || buildDirectory.trim().isEmpty()) {
            return;
        }
        validateInside("buildDirectory", buildDirectory, pythonRoot, false);
    }

    private static Path realRoot(String path, String description) {
        try {
            return Paths.get(path).toAbsolutePath().normalize().toRealPath();
        } catch (Exception e) {
            // The root may not exist yet on a fresh install; fall back to the normalized path.
            return Paths.get(path).toAbsolutePath().normalize();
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

        /** The dependency lock of the built environment. */
        private volatile String dependencyLock;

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

        void lock(String lockFile) {
            dependencyLock = lockFile;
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
