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

package org.apache.streampark.console.core.controller;

import org.apache.streampark.common.configuration.Workspace;
import org.apache.streampark.common.util.PyFlinkEnvBuilder;
import org.apache.streampark.common.util.PyFlinkEnvUtils;
import org.apache.streampark.console.base.domain.RestResponseBody;
import org.apache.streampark.console.core.request.flink.PyFlinkBuildRequest;
import org.apache.streampark.console.core.request.flink.PyFlinkCheckRequest;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

/** Console endpoints for the first-class PyFlink lifecycle. */
@Validated
@RestController
@RequestMapping("flink/pyflink")
public class PyFlinkController {

    /** Validate a Python home and preview the commands required to build a PyFlink environment. */
    @PostMapping("check")
    public RestResponseBody<Map<String, Object>> check(@RequestBody PyFlinkCheckRequest request) {
        String pythonExecutable = PyFlinkEnvUtils.resolvePythonExecutable(request.getPythonHome());
        String venvDirectory = request.getVenvDirectory() == null || request.getVenvDirectory().trim().isEmpty()
            ? ".pyflink-venv"
            : request.getVenvDirectory().trim();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pythonHomeValid", PyFlinkEnvUtils.isValidPythonHome(request.getPythonHome()));
        result.put("pythonExecutable", pythonExecutable);
        result.put("venvDirectory", venvDirectory);
        result.put(
            "commands",
            PyFlinkEnvUtils.buildVenvCommands(
                pythonExecutable,
                venvDirectory,
                request.getRequirementsFile(),
                request.getPyflinkVersion()));
        return RestResponseBody.success(result);
    }

    /** Build the managed PyFlink virtual environment and package it as venv.zip. */
    @PostMapping("build")
    public RestResponseBody<Map<String, Object>> build(@RequestBody PyFlinkBuildRequest request)
        throws Exception {
        String buildDirectory = request.getBuildDirectory() == null || request.getBuildDirectory().trim().isEmpty()
            ? Paths.get(Workspace.LOCAL.python, "build").toString()
            : request.getBuildDirectory().trim();
        PyFlinkEnvBuilder.BuildResult result = PyFlinkEnvBuilder.build(
            request.getPythonHome(),
            request.getRequirementsFile(),
            request.getPyflinkVersion(),
            Paths.get(buildDirectory));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", result.isSuccess());
        response.put("archive", result.getArchive() == null ? null : result.getArchive().toString());
        response.put("logs", result.getLogs());
        return RestResponseBody.success(response);
    }
}
