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

package org.apache.streampark.console.core.service.application.impl;

import org.apache.streampark.common.enums.FlinkDeployMode;
import org.apache.streampark.console.core.entity.ApplicationBuildPipeline;
import org.apache.streampark.flink.packer.pipeline.PipelineStatusEnum;
import org.apache.streampark.flink.packer.pipeline.PipelineTypeEnum;
import org.apache.streampark.flink.packer.pipeline.ShadedBuildResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.apache.streampark.console.core.service.application.impl.FlinkApplicationBuildPipelineServiceImpl.canReuse;
import static org.assertj.core.api.Assertions.assertThat;

class BuildReuseTest {

    @Test
    void validatesStoredResultAndFile(@TempDir Path home) throws Exception {
        Path jar = home.resolve("job.jar");
        ApplicationBuildPipeline pipe = new ApplicationBuildPipeline()
            .setPipeType(PipelineTypeEnum.FLINK_STANDALONE)
            .setPipeStatus(PipelineStatusEnum.SUCCESS);
        assertThat(canReuse(FlinkDeployMode.REMOTE, null)).isFalse();
        assertThat(canReuse(FlinkDeployMode.REMOTE, pipe)).isFalse();
        pipe.setBuildResult(new ShadedBuildResponse(home.toString(), jar.toString()));
        assertThat(canReuse(FlinkDeployMode.REMOTE, pipe)).isFalse();
        Files.createFile(jar);
        assertThat(canReuse(FlinkDeployMode.REMOTE, pipe)).isFalse();
        Files.write(jar, new byte[]{1});
        assertThat(canReuse(FlinkDeployMode.REMOTE, pipe)).isTrue();
        assertThat(canReuse(FlinkDeployMode.YARN_SESSION, pipe)).isTrue();
        assertThat(canReuse(FlinkDeployMode.YARN_PER_JOB, pipe)).isTrue();
        assertThat(canReuse(FlinkDeployMode.KUBERNETES_NATIVE_SESSION, pipe)).isFalse();
        pipe.setPipeType(PipelineTypeEnum.FLINK_NATIVE_K8S_SESSION);
        assertThat(canReuse(FlinkDeployMode.KUBERNETES_NATIVE_SESSION, pipe)).isTrue();
        assertThat(canReuse(FlinkDeployMode.KUBERNETES_NATIVE_APPLICATION, pipe)).isFalse();
        assertThat(canReuse(FlinkDeployMode.YARN_APPLICATION, pipe)).isFalse();
        pipe.setPipeStatus(PipelineStatusEnum.RUNNING);
        assertThat(canReuse(FlinkDeployMode.KUBERNETES_NATIVE_SESSION, pipe)).isFalse();
    }
}
