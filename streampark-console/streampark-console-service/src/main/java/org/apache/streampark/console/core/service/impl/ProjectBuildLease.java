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

import org.apache.streampark.console.core.enums.BuildStateEnum;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

final class ProjectBuildLease {

    private static final String NODE = UUID.randomUUID().toString();
    private static final int BUSY = BuildStateEnum.BUILDING.get();
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final long id;
    private final String token = NODE + ":" + UUID.randomUUID();

    ProjectBuildLease(PlatformTransactionManager manager, JdbcTemplate db, long id) {
        this.db = db;
        this.id = id;
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(10);
    }

    void claim() {
        db.update("INSERT INTO t_project_build_lease (project_id,owner_id,heartbeat) VALUES (?,?,CURRENT_TIMESTAMP)",
            id, token);
    }

    boolean renew() {
        return db.update(
            "UPDATE t_project_build_lease SET heartbeat=CURRENT_TIMESTAMP WHERE project_id=? AND owner_id=?", id,
            token) == 1;
    }

    static void recover(JdbcTemplate db) {
        Timestamp now = db.queryForObject("SELECT CURRENT_TIMESTAMP", Timestamp.class);
        Timestamp cutoff = new Timestamp(now.getTime() - 300000L);
        List<Long> expired = db.queryForList(
            "SELECT project_id FROM t_project_build_lease WHERE project_id>0 AND heartbeat<? ORDER BY project_id FOR UPDATE",
            Long.class, cutoff);
        for (Long project : expired) {
            if (db.update("DELETE FROM t_project_build_lease WHERE project_id=? AND heartbeat<?", project,
                cutoff) == 1) {
                db.update("UPDATE t_flink_project SET build_state=? WHERE id=? AND build_state=?",
                    BuildStateEnum.FAILED.get(), project, BUSY);
            }
        }
    }

    boolean finish(int state) {
        if (state == BUSY) {
            return renew();
        }
        return Boolean.TRUE.equals(tx.execute(status -> {
            if (db.update("DELETE FROM t_project_build_lease WHERE project_id=? AND owner_id=?", id, token) != 1) {
                return false;
            }
            db.update("UPDATE t_flink_project SET build_state=? WHERE id=? AND build_state=?", state, id, BUSY);
            return true;
        }));
    }
}
