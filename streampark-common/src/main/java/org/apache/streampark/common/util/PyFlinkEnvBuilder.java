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
            java.nio.file.Paths.get(Workspace.LOCAL.pythonVenv));
    }

    /** Build with an explicit archive target, primarily for tests and custom deployments. */
    public static BuildResult build(
                                     String pythonHome,
                                     String requirementsFile,
                                     String pyFlinkVersion,
                                     Path buildRoot,
                                     Path archive) throws IOException, InterruptedException {
        if (!PyFlinkEnvUtils.isValidPythonHome(pythonHome)) {
            throw new IllegalArgumentException("Invalid Python home: " + pythonHome);
        }
        Path root = buildRoot.toAbsolutePath();
        Files.createDirectories(root);
        Path venv = root.resolve("venv");
        Files.createDirectories(venv);

        String pythonExecutable = PyFlinkEnvUtils.resolvePythonExecutable(pythonHome);
        List<List<String>> commands = PyFlinkEnvUtils.buildVenvArgv(
            pythonExecutable, venv.toString(), requirementsFile, pyFlinkVersion);

        List<String> logs = new ArrayList<>();
        for (List<String> command : commands) {
            ProcessResult result = run(command, root);
            logs.add("$ " + String.join(" ", command));
            logs.add(result.output);
            if (result.exitCode != 0) {
                return new BuildResult(false, null, logs);
            }
        }

        Files.createDirectories(archive.toAbsolutePath().getParent());
        PyFlinkPackagingUtils.createPythonArchive(root, archive);
        logs.add("PyFlink environment archive: " + archive);
        logs.add("Set python.executable and python.client.executable to "
            + PyFlinkEnvUtils.venvPythonExecutable("venv") + " for submitted jobs.");
        return new BuildResult(true, archive, logs);
    }

    private static ProcessResult run(List<String> command, Path workingDirectory) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(workingDirectory.toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        StringBuilder output = new StringBuilder();
        try (BufferedReader reader =
                 new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append('\n');
            }
        }
        boolean finished = process.waitFor(COMMAND_TIMEOUT_MINUTES, TimeUnit.MINUTES);
        if (!finished) {
            process.destroyForcibly();
            return new ProcessResult(-1, output + "\nCommand timed out after " + COMMAND_TIMEOUT_MINUTES + " minutes");
        }
        return new ProcessResult(process.exitValue(), output.toString());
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

        ProcessResult(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }
    }
}
