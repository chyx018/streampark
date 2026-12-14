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

import org.apache.hadoop.fs.FileStatus;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.fs.permission.FsPermission;
import org.apache.hadoop.hdfs.DistributedFileSystem;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class HdfsCopyTargetTest {

    private static final Path SRC = new Path("/streampark/python/venv.zip");

    @Test
    void shouldUseNewDestinationAsTargetFile() throws IOException {
        DistributedFileSystem fs = fileSystem(false, false);

        Path target = HdfsUtils.resolveCopyTarget(fs, SRC, new Path("/streampark/python/venv-1.zip"));

        assertThat(target).isEqualTo(new Path("/streampark/python/venv-1.zip"));
    }

    @Test
    void shouldUseExistingFileAsTarget() throws IOException {
        DistributedFileSystem fs = fileSystem(true, false);

        Path target = HdfsUtils.resolveCopyTarget(fs, SRC, new Path("/streampark/python/venv-1.zip"));

        assertThat(target).isEqualTo(new Path("/streampark/python/venv-1.zip"));
    }

    @Test
    void shouldCopyIntoExistingDirectory() throws IOException {
        DistributedFileSystem fs = fileSystem(true, true);

        Path target = HdfsUtils.resolveCopyTarget(fs, SRC, new Path("/streampark/python"));

        assertThat(target).isEqualTo(new Path("/streampark/python/venv.zip"));
    }

    private static DistributedFileSystem fileSystem(boolean exists, boolean directory) {
        return new DistributedFileSystem() {

            @Override
            public boolean exists(Path path) {
                return exists;
            }

            @Override
            public FileStatus getFileStatus(Path path) throws IOException {
                return new FileStatus(0L, directory, 1, 0L, 0L, 0L,
                    new FsPermission((short) 755), "streampark", "supergroup", path);
            }
        };
    }
}
