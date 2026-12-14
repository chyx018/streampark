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

import org.apache.streampark.common.configuration.Workspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Builds a PyFlink virtual environment archive from a configured Python installation. */
public final class PyFlinkEnvBuilder {

    private static final long COMMAND_TIMEOUT_MINUTES = 30;

    private PyFlinkEnvBuilder() {
    }

    /**
     * Create a virtual environment, install PyFlink and optional requirements, then package the
     * environment as {@code venv.zip} under the configured workspace.
     */
    public static BuildResult build(
                                    String pythonHome,
                                    String requirementsFile,
                                    String pyFlinkVersion,
                                    Path buildRoot) throws IOException, InterruptedException {
        return build(pythonHome, requirementsFile, pyFlinkVersion, buildRoot,
            java.nio.file.Paths.get(Workspace.LOCAL.pythonVenv), null);
    }

    /** Build with an explicit archive target, primarily for tests and custom deployments. */
    public static BuildResult build(
                                    String pythonHome,
                                    String requirementsFile,
                                    String pyFlinkVersion,
                                    Path buildRoot,
                                    Path archive) throws IOException, InterruptedException {
        return build(pythonHome, requirementsFile, pyFlinkVersion, buildRoot, archive, null);
    }

    /**
     * Build with a live output consumer, used by the console to report progress of a long running
     * virtual environment build.
     */
    public static BuildResult build(
                                    String pythonHome,
                                    String requirementsFile,
                                    String pyFlinkVersion,
                                    Path buildRoot,
                                    Path archive,
                                    Consumer<String> onOutput) throws IOException, InterruptedException {
        return build(pythonHome, requirementsFile, pyFlinkVersion, buildRoot, archive, onOutput, null);
    }

    /**
     * Build with a cancellation handle so a console user can abort a long install. Cancelling kills
     * the running command and reports the build as unsuccessful.
     */
    public static BuildResult build(
                                    String pythonHome,
                                    String requirementsFile,
                                    String pyFlinkVersion,
                                    Path buildRoot,
                                    Path archive,
                                    Consumer<String> onOutput,
                                    BuildHandle handle) throws IOException, InterruptedException {
        if (!PyFlinkEnvUtils.isValidPythonHome(pythonHome)) {
            throw new IllegalArgumentException("Invalid Python home: " + pythonHome);
        }
        Path root = buildRoot.toAbsolutePath();
        Files.createDirectories(root);
        Path venv = root.resolve("venv");
        cleanPreviousVenv(venv, onOutput);

        String pythonExecutable = PyFlinkEnvUtils.resolvePythonExecutable(pythonHome);
        List<List<String>> commands = PyFlinkEnvUtils.buildVenvArgv(
            pythonExecutable, venv.toString(), requirementsFile, pyFlinkVersion);

        List<String> logs = new ArrayList<>();
        Map<String, String> environment = PyFlinkProcessRunner.isolatedEnvironment(root);
        PyFlinkProcessRunner.prepareEnvironment(root);
        for (List<String> command : commands) {
            if (isCancelled(handle)) {
                return cancelled(logs);
            }
            emit(onOutput, "$ " + String.join(" ", command));
            PyFlinkProcessRunner.Result result =
                PyFlinkProcessRunner.run(command, root, environment, onOutput, handle,
                    COMMAND_TIMEOUT_MINUTES);
            logs.add("$ " + String.join(" ", command));
            logs.add(result.getOutput());
            if (result.isCancelled() || isCancelled(handle)) {
                return cancelled(logs);
            }
            if (!result.isSuccess()) {
                return new BuildResult(false, null, null, logs);
            }
        }
        if (isCancelled(handle)) {
            return cancelled(logs);
        }

        Path lockFile = writeDependencyLock(venv, root, environment, onOutput, handle, logs);
        if (lockFile == null) {
            return new BuildResult(false, null, null, logs);
        }

        PyFlinkPackagingUtils.createPythonArchive(root, archive);
        emit(onOutput, "PyFlink environment archive: " + archive);
        logs.add("PyFlink environment archive: " + archive);
        logs.add("Dependency lock: " + lockFile);
        logs.add("Set python.executable and python.client.executable to "
            + PyFlinkEnvUtils.submittedPythonExecutable() + " for submitted jobs.");
        return new BuildResult(true, archive, lockFile, logs);
    }

    private static boolean isCancelled(BuildHandle handle) {
        return handle != null && handle.isCancelled();
    }

    private static BuildResult cancelled(List<String> logs) {
        logs.add("Build cancelled");
        return new BuildResult(false, null, null, logs);
    }

    /**
     * Record the exact versions installed into the virtual environment. The lock makes a rebuild
     * reproducible and lets a restarted build detect an environment that was built from other
     * versions.
     */
    private static Path writeDependencyLock(Path venv,
                                            Path root,
                                            Map<String, String> environment,
                                            Consumer<String> onOutput,
                                            BuildHandle handle,
                                            List<String> logs) throws IOException, InterruptedException {
        String venvPython = PyFlinkEnvUtils.venvPythonExecutable(venv.toString());
        List<String> command = List.of(venvPython, "-m", "pip", "freeze", "--all");
        emit(onOutput, "$ " + String.join(" ", command));
        PyFlinkProcessRunner.Result result =
            PyFlinkProcessRunner.run(command, root, environment, onOutput, handle,
                COMMAND_TIMEOUT_MINUTES);
        logs.add("$ " + String.join(" ", command));
        logs.add(result.getOutput());
        if (!result.isSuccess()) {
            return null;
        }
        try {
            Path lockFile = VenvDependencyLock.write(root, result.getOutput());
            emit(onOutput, "Dependency lock: " + lockFile);
            return lockFile;
        } catch (IOException e) {
            emit(onOutput, "Failed to write dependency lock: " + e.getMessage());
            return null;
        }
    }

    /**
     * Drop the previous virtual environment so a rebuild cannot reuse packages installed for
     * another Python or PyFlink version. Only directories carrying a {@code pyvenv.cfg} marker are
     * removed, so a mistyped build directory never loses unrelated content.
     */
    private static void cleanPreviousVenv(Path venv, Consumer<String> onOutput) throws IOException {
        if (!Files.isDirectory(venv) || !Files.isRegularFile(venv.resolve("pyvenv.cfg"))) {
            return;
        }
        emit(onOutput, "Removing previous virtual environment: " + venv);
        try (java.util.stream.Stream<Path> paths = Files.walk(venv)) {
            List<Path> descending = paths.sorted(java.util.Comparator.reverseOrder())
                .collect(Collectors.toList());
            for (Path path : descending) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void emit(Consumer<String> onOutput, String line) {
        if (onOutput != null) {
            onOutput.accept(line);
        }
    }

    /** Cooperative cancellation handle for a running build. */
    public static final class BuildHandle {

        private volatile boolean cancelled;

        private volatile Process process;

        /** Request cancellation and kill the command (and its children) that is currently running. */
        public void cancel() {
            cancelled = true;
            Process running = process;
            if (running != null) {
                destroyTree(running);
            }
        }

        /** Terminate a process together with every descendant it spawned. */
        private static void destroyTree(Process process) {
            PyFlinkProcessRunner.kill(process);
        }

        public boolean isCancelled() {
            return cancelled;
        }

        void attach(Process running) {
            process = running;
            if (cancelled) {
                destroyTree(running);
            }
        }

        void detach() {
            process = null;
        }
    }

    /** Result of a virtual environment build. */
    public static final class BuildResult {

        private final boolean success;
        private final Path archive;
        private final Path lockFile;
        private final List<String> logs;

        BuildResult(boolean success, Path archive, Path lockFile, List<String> logs) {
            this.success = success;
            this.archive = archive;
            this.lockFile = lockFile;
            this.logs = List.copyOf(logs);
        }

        /** The dependency lock of the built environment, null when the build failed. */
        public Path getLockFile() {
            return lockFile;
        }

        public boolean isSuccess() {
            return success;
        }

        public Path getArchive() {
            return archive;
        }

        public List<String> getLogs() {
            return logs;
        }
    }
}
