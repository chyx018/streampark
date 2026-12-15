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

package org.apache.streampark.console.core.service.impl;

import org.apache.streampark.console.core.entity.Project;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

class ProjectAdmissionTest {

    @Test
    void rejectsAtCapacity() {
        assertThat(ProjectServiceImpl.limitReached(5, 6)).isFalse();
        assertThat(ProjectServiceImpl.limitReached(6, 6)).isTrue();
        assertThat(ProjectServiceImpl.limitReached(7, 6)).isTrue();
        assertThat(ProjectServiceImpl.limitReached(0, 0)).isTrue();
        assertThat(ProjectServiceImpl.limitReached(6, -1)).isFalse();
    }

    @Test
    void missingDistributionIsNotAnError(@TempDir Path home) {
        ProjectServiceImpl service = spy(new ProjectServiceImpl());
        Project project = mock(Project.class);
        doReturn(project).when(service).getById(1L);
        doReturn(home.resolve("missing").toFile()).when(project).getDistHome();
        assertThat(service.getAppConfPath(1L, "module")).isNull();
    }
}
