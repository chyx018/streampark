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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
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
        for (List<String> command : commands) {
            if (isCancelled(handle)) {
                return cancelled(logs);
            }
            emit(onOutput, "$ " + String.join(" ", command));
            ProcessResult result = run(command, root, onOutput, handle);
            logs.add("$ " + String.join(" ", command));
            logs.add(result.output);
            if (result.cancelled || isCancelled(handle)) {
                return cancelled(logs);
            }
            if (result.exitCode != 0) {
                return new BuildResult(false, null, logs);
            }
        }
        if (isCancelled(handle)) {
            return cancelled(logs);
        }

        PyFlinkPackagingUtils.createPythonArchive(root, archive);
        emit(onOutput, "PyFlink environment archive: " + archive);
        logs.add("PyFlink environment archive: " + archive);
        logs.add("Set python.executable and python.client.executable to "
            + PyFlinkEnvUtils.submittedPythonExecutable() + " for submitted jobs.");
        return new BuildResult(true, archive, logs);
    }

    private static boolean isCancelled(BuildHandle handle) {
        return handle != null && handle.isCancelled();
    }

    /**
     * Kill the command and any children it spawned (pip may fork compilers/installers that would
     * otherwise outlive the build). Uses the standard ProcessHandle tree, so it works on both
     * Windows and Linux without shelling out to taskkill/pkill.
     */
    private static void killProcess(Process process, BuildHandle handle) {
        if (handle != null) {
            handle.cancel();
        }
        try {
            process.descendants().forEach(child -> child.destroyForcibly());
        } catch (Throwable ignored) {
            // Best effort: the direct child is still terminated below.
        }
        process.destroyForcibly();
    }

    private static BuildResult cancelled(List<String> logs) {
        logs.add("Build cancelled");
        return new BuildResult(false, null, logs);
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

    private static ProcessResult run(
                                     List<String> command,
                                     Path workingDirectory,
                                     Consumer<String> onOutput,
                                     BuildHandle handle) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(workingDirectory.toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        if (handle != null) {
            handle.attach(process);
        }
        StringBuilder output = new StringBuilder();
        Thread pump = new Thread(() -> drain(process, output, onOutput), "pyflink-env-builder-output");
        pump.setDaemon(true);
        pump.start();
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(COMMAND_TIMEOUT_MINUTES);
        boolean finished = false;
        boolean cancelled = false;
        boolean timedOut = false;
        try {
            while (!finished) {
                finished = process.waitFor(500, TimeUnit.MILLISECONDS);
                if (isCancelled(handle)) {
                    cancelled = true;
                    killProcess(process, handle);
                    break;
                }
                if (System.nanoTime() > deadline) {
                    timedOut = true;
                    killProcess(process, handle);
                    break;
                }
            }
        } finally {
            if (handle != null) {
                handle.detach();
            }
        }
        if (cancelled) {
            pump.join(TimeUnit.SECONDS.toMillis(10));
            return new ProcessResult(-2, output + "\nBuild cancelled", true);
        }
        if (timedOut) {
            pump.join(TimeUnit.SECONDS.toMillis(10));
            String message = output + "\nCommand timed out after " + COMMAND_TIMEOUT_MINUTES + " minutes";
            return new ProcessResult(-1, message, false);
        }
        pump.join(TimeUnit.SECONDS.toMillis(30));
        return new ProcessResult(process.exitValue(), output.toString(), false);
    }

    private static void drain(Process process, StringBuilder output, Consumer<String> onOutput) {
        try (
            BufferedReader reader =
                new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                synchronized (output) {
                    output.append(line).append('\n');
                }
                emit(onOutput, line);
            }
        } catch (IOException e) {
            emit(onOutput, "Failed to read process output: " + e.getMessage());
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
            try {
                process.descendants().forEach(child -> child.destroyForcibly());
            } catch (Throwable ignored) {
                // Best effort: always terminate the direct child below.
            }
            process.destroyForcibly();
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
        private final List<String> logs;

        BuildResult(boolean success, Path archive, List<String> logs) {
            this.success = success;
            this.archive = archive;
            this.logs = List.copyOf(logs);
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

    private static final class ProcessResult {

        private final int exitCode;
        private final String output;
        private final boolean cancelled;

        ProcessResult(int exitCode, String output, boolean cancelled) {
            this.exitCode = exitCode;
            this.output = output;
            this.cancelled = cancelled;
        }
    }
}
