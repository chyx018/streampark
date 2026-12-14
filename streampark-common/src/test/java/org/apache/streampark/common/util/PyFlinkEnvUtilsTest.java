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

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PyFlinkEnvUtilsTest {

    @Test
    void shouldFallbackToPython3WhenHomeIsBlank() {
        assertEquals("python3", PyFlinkEnvUtils.resolvePythonExecutable(""));
    }

    @Test
    void shouldRejectBlankPythonHome() {
        assertFalse(PyFlinkEnvUtils.isValidPythonHome(null));
        assertFalse(PyFlinkEnvUtils.isValidPythonHome("  "));
    }

    @Test
    void shouldBuildVenvCommandsWithVersionAndRequirements() {
        List<String> commands = PyFlinkEnvUtils.buildVenvCommands(
            "python3", "/tmp/venv", "/tmp/requirements.txt", "1.20.1");
        assertEquals(3, commands.size());
        assertEquals("python3 -m venv /tmp/venv", commands.get(0));
        String venvPython = PyFlinkEnvUtils.venvPythonExecutable("/tmp/venv");
        assertEquals(venvPython
            + " -m pip install --disable-pip-version-check --no-input apache-flink==1.20.1",
            commands.get(1));
        assertEquals(venvPython
            + " -m pip install --disable-pip-version-check --no-input -r /tmp/requirements.txt",
            commands.get(2));
    }

    @Test
    void shouldKeepPathsContainingSpacesAsSingleArguments() {
        List<List<String>> commands = PyFlinkEnvUtils.buildVenvArgv(
            "python3", "C:\\tmp my venv", "C:\\tmp my reqs.txt", "1.20.1");
        assertEquals(List.of("python3", "-m", "venv", "C:\\tmp my venv"), commands.get(0));
        assertEquals(
            List.of(PyFlinkEnvUtils.venvPythonExecutable("C:\\tmp my venv"), "-m", "pip", "install",
                "--disable-pip-version-check", "--no-input", "apache-flink==1.20.1"),
            commands.get(1));
        assertEquals(
            List.of(PyFlinkEnvUtils.venvPythonExecutable("C:\\tmp my venv"), "-m", "pip", "install",
                "--disable-pip-version-check", "--no-input", "-r", "C:\\tmp my reqs.txt"),
            commands.get(2));
    }

    @Test
    void shouldBuildOnlyVenvCommandWhenNoExtras() {
        List<String> commands = PyFlinkEnvUtils.buildVenvCommands("python3", "/tmp/venv", "", "");
        assertEquals(1, commands.size());
    }

    @Test
    void shouldExposeSubmittedExecutableInsideTheArchive() {
        String executable = PyFlinkEnvUtils.submittedPythonExecutable();
        assertTrue(executable.startsWith("venv.zip/venv/"));
        assertTrue(executable.endsWith("/python3") || executable.endsWith("/python.exe"));
    }
}
