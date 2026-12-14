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

package org.apache.streampark.console.core.task;

import org.apache.streampark.console.core.metrics.ConsoleMetrics;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

import java.util.Map;

/**
 * Reports the runtime counters of the console.
 *
 * <p>The report is written to the log instead of a monitoring stack, so a single active instance
 * can be watched without an additional service. The connection pool is reported when the console
 * runs on HikariCP.
 */
@Slf4j
@Component
public class MetricsReportTask {

    private final ObjectProvider<DataSource> dataSourceProvider;

    public MetricsReportTask(ObjectProvider<DataSource> dataSourceProvider) {
        this.dataSourceProvider = dataSourceProvider;
        registerPoolGauges();
    }

    /** Report the counters of the console in a fixed interval. */
    @Scheduled(fixedDelayString = "${streampark.metrics.report-interval-ms:300000}", initialDelayString = "${streampark.metrics.report-initial-delay-ms:60000}")
    public void report() {
        Map<String, Long> metrics = ConsoleMetrics.snapshot();
        if (metrics.isEmpty()) {
            return;
        }
        log.info("Console metrics: {}", metrics);
    }

    private void registerPoolGauges() {
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (!(dataSource instanceof com.zaxxer.hikari.HikariDataSource)) {
            return;
        }
        com.zaxxer.hikari.HikariDataSource hikari = (com.zaxxer.hikari.HikariDataSource) dataSource;
        ConsoleMetrics.registerGauge("db.pool.total", () -> poolValue(hikari, 0));
        ConsoleMetrics.registerGauge("db.pool.active", () -> poolValue(hikari, 1));
        ConsoleMetrics.registerGauge("db.pool.idle", () -> poolValue(hikari, 2));
        ConsoleMetrics.registerGauge("db.pool.waiting", () -> poolValue(hikari, 3));
    }

    private static long poolValue(com.zaxxer.hikari.HikariDataSource hikari, int kind) {
        com.zaxxer.hikari.HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
        if (pool == null) {
            return -1L;
        }
        switch (kind) {
            case 0:
                return pool.getTotalConnections();
            case 1:
                return pool.getActiveConnections();
            case 2:
                return pool.getIdleConnections();
            default:
                return pool.getThreadsAwaitingConnection();
        }
    }
}
