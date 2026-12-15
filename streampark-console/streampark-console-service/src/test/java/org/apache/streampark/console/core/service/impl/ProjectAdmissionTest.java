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

import org.apache.streampark.console.base.exception.ApiAlertException;
import org.apache.streampark.console.core.entity.Project;
import org.apache.streampark.console.core.enums.BuildStateEnum;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

    @Test
    void differentProjectsShareTheLastSlot() throws Exception {
        race(2L, 1);
    }

    @Test
    void sameProjectCannotBeAdmittedTwice() throws Exception {
        race(1L, 2);
    }

    private void race(long second, int limit) throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";LOCK_TIMEOUT=5000";
        DriverManagerDataSource source = new DriverManagerDataSource(url);
        try (Connection keepAlive = source.getConnection()) {
            JdbcTemplate db = new JdbcTemplate(source);
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                new org.springframework.core.io.ClassPathResource("project-build-lease.sql")).execute(source);
            db.execute("CREATE TABLE t_flink_project(id BIGINT PRIMARY KEY, build_state INT)");
            db.execute("INSERT INTO t_flink_project VALUES (1, 2), (2, 2)");
            CyclicBarrier barrier = new CyclicBarrier(2);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                List<Future<Integer>> results = new ArrayList<>();
                for (long id : new long[]{1L, second}) {
                    results.add(pool.submit(() -> {
                        DriverManagerDataSource node = new DriverManagerDataSource(url);
                        barrier.await(5, TimeUnit.SECONDS);
                        try {
                            ProjectServiceImpl.reserve(
                                new ProjectBuildLease(new DataSourceTransactionManager(node), new JdbcTemplate(node),
                                    id),
                                new DataSourceTransactionManager(node), new JdbcTemplate(node),
                                id, limit, Project::new);
                            return 1;
                        } catch (ApiAlertException rejected) {
                            return 0;
                        }
                    }));
                }
                assertThat(results.get(0).get(15, TimeUnit.SECONDS) + results.get(1).get(15, TimeUnit.SECONDS))
                    .isEqualTo(1);
                assertThat(db.queryForObject("SELECT COUNT(*) FROM t_flink_project WHERE build_state=?", Integer.class,
                    BuildStateEnum.BUILDING.get())).isEqualTo(1);
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void expiredOwnerCannotFinishNewBuild() throws Exception {
        DriverManagerDataSource source = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID());
        try (Connection keepAlive = source.getConnection()) {
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                new org.springframework.core.io.ClassPathResource("project-build-lease.sql")).execute(source);
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                new org.springframework.core.io.ClassPathResource("project-build-lease.sql")).execute(source);
            JdbcTemplate db = new JdbcTemplate(source);
            db.execute("CREATE TABLE t_flink_project(id BIGINT PRIMARY KEY, build_state INT)");
            db.execute("INSERT INTO t_flink_project VALUES (1,2)");
            DataSourceTransactionManager manager = new DataSourceTransactionManager(source);
            ProjectBuildLease old = new ProjectBuildLease(manager, db, 1L);
            ProjectServiceImpl.reserve(old, manager, db, 1L, 1, Project::new);
            assertThat(old.renew()).isTrue();
            db.update("UPDATE t_project_build_lease SET heartbeat=? WHERE project_id=1", new java.sql.Timestamp(0));
            ProjectBuildLease next = new ProjectBuildLease(manager, db, 1L);
            ProjectServiceImpl.reserve(next, manager, db, 1L, 1, Project::new);
            assertThat(old.renew()).isFalse();
            assertThat(old.finish(BuildStateEnum.FAILED.get())).isFalse();
            assertThat(next.renew()).isTrue();
            assertThat(next.finish(BuildStateEnum.SUCCESSFUL.get())).isTrue();
            assertThat(db.queryForObject("SELECT build_state FROM t_flink_project WHERE id=1", Integer.class))
                .isEqualTo(BuildStateEnum.SUCCESSFUL.get());
        }
    }
}
