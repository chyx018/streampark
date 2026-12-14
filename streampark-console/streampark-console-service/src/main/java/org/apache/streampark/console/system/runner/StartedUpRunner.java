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

package org.apache.streampark.console.system.runner;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.function.Function;

@Order
@Slf4j
@Component
public class StartedUpRunner implements ApplicationRunner {

    /** The property that holds the port the console listens on. */
    static final String SERVER_PORT_KEY = "server.port";

    /** The port used when neither the spring environment nor the system properties define it. */
    static final String DEFAULT_SERVER_PORT = "10000";

    /** The version reported when the console is not started from a packaged jar. */
    static final String UNKNOWN_VERSION = "unknown";

    @Autowired
    private ConfigurableApplicationContext context;

    @Autowired
    private Environment environment;

    @Override
    public void run(ApplicationArguments args) {
        if (context.isActive()) {
            String port = resolvePort(key -> environment == null ? null : environment.getProperty(key));
            String version = resolveVersion();
            System.out.println("\n");
            System.out.println("        _____ __                                             __       ");
            System.out.println("       / ___// /_________  ____ _____ ___  ____  ____ ______/ /__     ");
            System.out.println("       \\__ \\/ __/ ___/ _ \\/ __ `/ __ `__ \\/ __ \\  __ `/ ___/ //_/");
            System.out.println("      ___/ / /_/ /  /  __/ /_/ / / / / / / /_/ / /_/ / /  / ,<        ");
            System.out.println("     /____/\\__/_/   \\___/\\__,_/_/ /_/ /_/ ____/\\__,_/_/  /_/|_|   ");
            System.out.println("                                       /_/                        \n\n");
            System.out.println("    Version:  " + version);
            System.out.println("    WebSite:  https://streampark.apache.org                           ");
            System.out.println("    GitHub :  https://github.com/apache/streampark          ");
            System.out.println("    Info   :  streampark-console start successful                     ");
            System.out.println("    Local  :  http://localhost:" + port);
            System.out.println("    Time   :  " + LocalDateTime.now() + "\n\n");
            System.setProperty("streampark.start.timestamp", System.currentTimeMillis() + "");
        }
    }

    /**
     * Resolve the port the console listens on. The spring environment wins because the port is
     * configured in {@code conf/config.yaml}, the system property is only a fallback.
     */
    static String resolvePort(Function<String, String> propertyLookup) {
        String port = propertyLookup == null ? null : propertyLookup.apply(SERVER_PORT_KEY);
        if (port == null || port.trim().isEmpty()) {
            port = System.getProperty(SERVER_PORT_KEY);
        }
        if (port == null || port.trim().isEmpty()) {
            port = DEFAULT_SERVER_PORT;
        }
        return port.trim();
    }

    /**
     * Resolve the version of the running console. The version is taken from the jar manifest, it is
     * unknown when the console is started from the classes of an ide.
     */
    static String resolveVersion() {
        Package pkg = StartedUpRunner.class.getPackage();
        String version = pkg == null ? null : pkg.getImplementationVersion();
        if (version == null || version.trim().isEmpty()) {
            return UNKNOWN_VERSION;
        }
        return version.trim();
    }
}
