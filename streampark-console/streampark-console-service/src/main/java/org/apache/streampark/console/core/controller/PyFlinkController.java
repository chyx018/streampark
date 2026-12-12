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
import org.apache.streampark.common.fs.FsOperator;
import org.apache.streampark.common.util.PyFlinkEnvUtils;
import org.apache.streampark.console.base.domain.RestResponseBody;
import org.apache.streampark.console.core.request.flink.PyFlinkBuildRequest;
import org.apache.streampark.console.core.request.flink.PyFlinkCheckRequest;
import org.apache.streampark.console.core.task.PyFlinkVenvBuildManager;

import org.apache.shiro.authz.annotation.RequiresPermissions;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Console endpoints for the first-class PyFlink lifecycle.
 *
 * <p>These endpoints use Shiro's {@code @RequiresPermissions} rather than the project's custom
 * {@code @Permission}. That is intentional: the managed PyFlink venv is a single instance-level
 * resource shared by all teams (one archive at {@code Workspace.LOCAL.pythonVenv}), so there is no
 * per-app or per-team id to resolve for {@code @Permission(app/team=...)}. Access is gated purely by
 * the {@code pyflink:view} / {@code pyflink:build} permissions, which are enforced by Shiro.
 */
@Validated
@RestController
@RequestMapping("flink/pyflink")
public class PyFlinkController {

    @Autowired
    private PyFlinkVenvBuildManager buildManager;

    /** Validate a Python home and preview the commands required to build a PyFlink environment. */
    @PostMapping("check")
    @RequiresPermissions("pyflink:view")
    public RestResponseBody<Map<String, Object>> check(@RequestBody PyFlinkCheckRequest request) {
        String pythonExecutable = PyFlinkEnvUtils.resolvePythonExecutable(request.getPythonHome());
        String venvDirectory = request.getVenvDirectory() == null || request.getVenvDirectory().trim().isEmpty()
            ? ".pyflink-venv"
            : request.getVenvDirectory().trim();
        String requirementsFile = request.getRequirementsFile() == null
            ? ""
            : request.getRequirementsFile().trim();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pythonHomeValid", PyFlinkEnvUtils.isValidPythonHome(request.getPythonHome()));
        result.put("pythonExecutable", pythonExecutable);
        result.put("venvDirectory", venvDirectory);
        result.put("requirementsFile", requirementsFile);
        result.put("requirementsFilePresent",
            requirementsFile.isEmpty() || isRequirementsFileInWorkspace(requirementsFile));
        result.put("submittedPythonExecutable", PyFlinkEnvUtils.submittedPythonExecutable());
        result.put("localArchive", Workspace.LOCAL.pythonVenv);
        result.put("localArchivePresent", FsOperator.lfs().exists(Workspace.LOCAL.pythonVenv));
        result.put("remoteArchive", Workspace.REMOTE.pythonVenv);
        result.put("remoteArchivePresent", remoteArchivePresent());
        result.put(
            "commands",
            PyFlinkEnvUtils.buildVenvCommands(
                pythonExecutable,
                venvDirectory,
                request.getRequirementsFile(),
                request.getPyflinkVersion()));
        return RestResponseBody.success(result);
    }

    /**
     * Only report requirements files that live inside the local workspace, so the preview endpoint
     * cannot be used to probe arbitrary files on the console host. Mirrors the build-side check.
     */
    private boolean isRequirementsFileInWorkspace(String requirementsFile) {
        try {
            if (requirementsFile.contains("..")) {
                return false;
            }
            Path root = Paths.get(Workspace.LOCAL.root).toAbsolutePath().normalize().toRealPath();
            Path file = Paths.get(requirementsFile).toRealPath();
            return file.startsWith(root) && Files.isRegularFile(file);
        } catch (Exception e) {
            return false;
        }
    }

    /** Whether the archive YARN submissions read from is already published. */
    private boolean remoteArchivePresent() {
        String remote = Workspace.REMOTE.pythonVenv;
        try {
            if (remote.startsWith("file:")) {
                return Files.exists(Paths.get(URI.create(remote)));
            }
            return FsOperator.hdfs().exists(remote);
        } catch (Exception e) {
            return false;
        }
    }

    /** Queue the managed PyFlink virtual environment build and return its initial status. */
    @PostMapping("build")
    @RequiresPermissions("pyflink:build")
    public RestResponseBody<PyFlinkVenvBuildManager.BuildStatus> build(
                                                                       @RequestBody PyFlinkBuildRequest request) {
        return RestResponseBody.success(buildManager.start(request));
    }

    /** Progress of the running or most recently finished virtual environment build. */
    @GetMapping("build/status")
    @RequiresPermissions("pyflink:view")
    public RestResponseBody<PyFlinkVenvBuildManager.BuildStatus> buildStatus() {
        return RestResponseBody.success(buildManager.latestStatus());
    }

    /** Cancel the running virtual environment build. */
    @PostMapping("build/cancel")
    @RequiresPermissions("pyflink:build")
    public RestResponseBody<Boolean> cancelBuild() {
        return RestResponseBody.success(buildManager.cancel());
    }
}
