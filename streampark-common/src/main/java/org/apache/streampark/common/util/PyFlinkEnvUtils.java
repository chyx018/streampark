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
        List<String> commands = new ArrayList<>();
        commands.add(pythonExecutable + " -m venv " + quote(venvDirectory));
        String pip = Paths.get(venvDirectory, "bin", "pip").toString();
        File windowsPip = Paths.get(venvDirectory, "Scripts", "pip.exe").toFile();
        if (windowsPip.isFile()) {
            pip = windowsPip.getAbsolutePath();
        }
        if (pyFlinkVersion != null && !pyFlinkVersion.trim().isEmpty()) {
            commands.add(quote(pip) + " install apache-flink==" + pyFlinkVersion.trim());
        }
        if (requirementsFile != null && !requirementsFile.trim().isEmpty()) {
            commands.add(quote(pip) + " install -r " + quote(requirementsFile.trim()));
        }
        return commands;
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
