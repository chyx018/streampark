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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs the external commands of a PyFlink virtual environment build.
 *
 * <p>The runner isolates the build from the console process: it starts the command with a private
 * home directory, a private pip cache and without inheriting the interpreter related variables of
 * the console. A cancelled build terminates the command together with every process it spawned, so
 * a restarted build never inherits a half written environment.
 */
public final class PyFlinkProcessRunner {

    /** Environment variables of the console that must not leak into a build. */
    private static final List<String> EXCLUDED_VARIABLES =
        List.of("PYTHONHOME", "PYTHONPATH", "PYTHONSTARTUP", "VIRTUAL_ENV", "PYTHONUSERBASE");

    private PyFlinkProcessRunner() {
    }

    /**
     * Build the environment of a virtual environment build. The console variables that would
     * change the interpreter or the package sources are removed, everything else is inherited.
     */
    public static Map<String, String> isolatedEnvironment(Path buildRoot) {
        Map<String, String> environment = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : System.getenv().entrySet()) {
            String name = entry.getKey();
            if (name == null || EXCLUDED_VARIABLES.contains(name.toUpperCase(java.util.Locale.ROOT))) {
                continue;
            }
            environment.put(name, entry.getValue());
        }
        Path root = buildRoot.toAbsolutePath();
        Path home = root.resolve(".home");
        Path pipCache = root.resolve(".pip-cache");
        environment.put("HOME", home.toString());
        environment.put("USERPROFILE", home.toString());
        environment.put("PIP_CACHE_DIR", pipCache.toString());
        environment.put("PIP_DISABLE_PIP_VERSION_CHECK", "1");
        environment.put("PIP_NO_INPUT", "1");
        environment.put("PYTHONNOUSERSITE", "1");
        environment.put("PYTHONDONTWRITEBYTECODE", "1");
        environment.put("PYTHONUTF8", "1");
        return environment;
    }

    /** Create the directories the isolated environment writes to. */
    public static void prepareEnvironment(Path buildRoot) throws IOException {
        Path root = buildRoot.toAbsolutePath();
        Files.createDirectories(root.resolve(".home"));
        Files.createDirectories(root.resolve(".pip-cache"));
    }

    /**
     * Run a command and collect its output.
     *
     * @param command the command and its arguments, never passed through a shell
     * @param workingDirectory the working directory of the command
     * @param environment the environment of the command, usually {@link #isolatedEnvironment}
     * @param onOutput receives every output line, may be null
     * @param handle the cancellation handle of the build, may be null
     * @param timeoutMinutes the timeout of the command in minutes
     */
    public static Result run(List<String> command,
                             Path workingDirectory,
                             Map<String, String> environment,
                             Consumer<String> onOutput,
                             PyFlinkEnvBuilder.BuildHandle handle,
                             long timeoutMinutes) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(workingDirectory.toFile());
        builder.redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().putAll(environment);
        Process process = builder.start();
        if (handle != null) {
            handle.attach(process);
        }
        StringBuilder output = new StringBuilder();
        Thread pump = new Thread(() -> drain(process, output, onOutput), "pyflink-build-output");
        pump.setDaemon(true);
        pump.start();
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(timeoutMinutes);
        boolean finished = false;
        boolean cancelled = false;
        boolean timedOut = false;
        try {
            while (!finished) {
                finished = process.waitFor(500, TimeUnit.MILLISECONDS);
                if (handle != null && handle.isCancelled()) {
                    cancelled = true;
                    kill(process);
                    break;
                }
                if (System.nanoTime() > deadline) {
                    timedOut = true;
                    kill(process);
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
            return new Result(-2, output + "\nBuild cancelled", true, false);
        }
        if (timedOut) {
            pump.join(TimeUnit.SECONDS.toMillis(10));
            return new Result(-1, output + "\nCommand timed out after " + timeoutMinutes + " minutes",
                false, true);
        }
        pump.join(TimeUnit.SECONDS.toMillis(30));
        return new Result(process.exitValue(), output.toString(), false, false);
    }

    /** Terminate a process together with every descendant it spawned. */
    public static void kill(Process process) {
        try {
            process.descendants().forEach(child -> child.destroyForcibly());
        } catch (Throwable ignored) {
            // Best effort: the direct child is still terminated below.
        }
        process.destroyForcibly();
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
                if (onOutput != null) {
                    onOutput.accept(line);
                }
            }
        } catch (IOException e) {
            if (onOutput != null) {
                onOutput.accept("Failed to read process output: " + e.getMessage());
            }
        }
    }

    /** Outcome of a command executed by the runner. */
    public static final class Result {

        private final int exitCode;

        private final String output;

        private final boolean cancelled;

        private final boolean timedOut;

        Result(int exitCode, String output, boolean cancelled, boolean timedOut) {
            this.exitCode = exitCode;
            this.output = output;
            this.cancelled = cancelled;
            this.timedOut = timedOut;
        }

        public int getExitCode() {
            return exitCode;
        }

        public String getOutput() {
            return output;
        }

        public boolean isCancelled() {
            return cancelled;
        }

        public boolean isTimedOut() {
            return timedOut;
        }

        public boolean isSuccess() {
            return exitCode == 0 && !cancelled && !timedOut;
        }
    }

    /** Convenience list builder used by the callers of the runner. */
    public static List<String> command(String... parts) {
        List<String> command = new ArrayList<>();
        for (String part : parts) {
            command.add(part);
        }
        return command;
    }
}
