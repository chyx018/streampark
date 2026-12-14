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

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VenvArchiveVersionsTest {

    @Test
    void historyNameIsStable() {
        assertThat(VenvArchiveVersions.historyName(42)).isEqualTo("venv-42.zip");
    }

    @Test
    void keepsNewestBuilds() {
        List<String> names = Arrays.asList(
            "venv-1.zip", "venv-3.zip", "venv-2.zip", "venv-5.zip", "venv-4.zip");
        assertThat(VenvArchiveVersions.expired(names, 3))
            .containsExactly("venv-2.zip", "venv-1.zip");
    }

    @Test
    void ignoresLiveAndUnrelatedFiles() {
        List<String> names = Arrays.asList(
            VenvArchiveVersions.LIVE_NAME, "venv.zip.tmp", "venv-abc.zip", "venv-7.zip");
        assertThat(VenvArchiveVersions.expired(names, 2)).isEmpty();
    }

    @Test
    void emptyWhenAtOrBelowLimit() {
        assertThat(VenvArchiveVersions.expired(Arrays.asList("venv-1.zip", "venv-2.zip"), 2))
            .isEmpty();
        assertThat(VenvArchiveVersions.expired(Collections.emptyList(), 3)).isEmpty();
    }
}
