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

import org.apache.commons.lang3.SystemUtils;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** Utilities for resolving Python interpreters and building PyFlink virtual environments. */
public final class PyFlinkEnvUtils {

    private PyFlinkEnvUtils() {
    }

    /** Resolve the Python executable inside a configured Python home. */
    public static String resolvePythonExecutable(String pythonHome) {
        if (pythonHome == null || pythonHome.trim().isEmpty()) {
            return "python3";
        }
        Path home = Paths.get(pythonHome.trim());
        Path candidate = home.resolve("bin").resolve("python3");
        if (candidate.toFile().isFile()) {
            return candidate.toString();
        }
        Path windowsCandidate = home.resolve("python.exe");
        if (windowsCandidate.toFile().isFile()) {
            return windowsCandidate.toString();
        }
        return home.resolve("bin").resolve("python").toString();
    }

    /** Build the command list that creates a PyFlink virtual environment and installs dependencies. */
    public static List<String> buildVenvCommands(
                                                 String pythonExecutable,
                                                 String venvDirectory,
                                                 String requirementsFile,
                                                 String pyFlinkVersion) {
        List<List<String>> argv = buildVenvArgv(
            pythonExecutable, venvDirectory, requirementsFile, pyFlinkVersion);
        List<String> commands = new ArrayList<>(argv.size());
        for (List<String> argumentList : argv) {
            StringBuilder command = new StringBuilder();
            for (String argument : argumentList) {
                if (command.length() > 0) {
                    command.append(' ');
                }
                command.append(quote(argument));
            }
            commands.add(command.toString());
        }
        return commands;
    }

    /**
     * Build the argument vectors behind {@link #buildVenvCommands}. Execution uses these lists
     * directly so that configured paths and versions never reach a shell parser.
     */
    public static List<List<String>> buildVenvArgv(
                                                   String pythonExecutable,
                                                   String venvDirectory,
                                                   String requirementsFile,
                                                   String pyFlinkVersion) {
        List<List<String>> commands = new ArrayList<>();
        commands.add(List.of(pythonExecutable, "-m", "venv", venvDirectory));
        String venvPython = venvPythonExecutable(venvDirectory);
        if (pyFlinkVersion != null && !pyFlinkVersion.trim().isEmpty()) {
            commands.add(pipInstall(venvPython, "apache-flink==" + pyFlinkVersion.trim()));
        }
        if (requirementsFile != null && !requirementsFile.trim().isEmpty()) {
            commands.add(pipInstall(venvPython, "-r", requirementsFile.trim()));
        }
        return commands;
    }

    /**
     * Build a pip install command that never waits for input and never checks the pip version, so
     * a build can run unattended inside the console.
     */
    public static List<String> pipInstall(String venvPython, String... arguments) {
        List<String> command = new ArrayList<>();
        command.add(venvPython);
        command.add("-m");
        command.add("pip");
        command.add("install");
        command.add("--disable-pip-version-check");
        command.add("--no-input");
        command.addAll(List.of(arguments));
        return command;
    }

    /** Resolve the interpreter created inside a virtual environment, before the directory exists. */
    public static String venvPythonExecutable(String venvDirectory) {
        return SystemUtils.IS_OS_WINDOWS
            ? Paths.get(venvDirectory, "Scripts", "python.exe").toString()
            : Paths.get(venvDirectory, "bin", "python").toString();
    }

    /**
     * Path of the interpreter inside {@code python.archives} as Flink extracts it for a submitted
     * job: the archive is unpacked under a directory named after the archive file, so a
     * {@code python/venv.zip} archive exposes {@code venv.zip/venv/bin/python3}.
     */
    public static String submittedPythonExecutable() {
        return SystemUtils.IS_OS_WINDOWS
            ? "venv.zip/venv/Scripts/python.exe"
            : "venv.zip/venv/bin/python3";
    }

    /** Validate that a configured Python home points to an existing directory. */
    public static boolean isValidPythonHome(String pythonHome) {
        if (pythonHome == null || pythonHome.trim().isEmpty()) {
            return false;
        }
        return new File(pythonHome.trim()).isDirectory();
    }

    private static String quote(String value) {
        return value.contains(" ") ? "\"" + value + "\"" : value;
    }
}
