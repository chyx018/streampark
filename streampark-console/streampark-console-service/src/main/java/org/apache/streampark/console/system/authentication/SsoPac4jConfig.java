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

package org.apache.streampark.console.system.authentication;

import org.pac4j.core.client.Client;
import org.pac4j.core.client.Clients;
import org.pac4j.core.config.Config;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Supplies the pac4j configuration that {@link SsoShiroPlugin} injects. The pac4j Spring Boot
 * integration used before Boot 4 contributed this bean on its own, the jakartaee modules do not, so
 * the console collects the clients a deployment registers and builds an empty configuration when
 * single sign-on is off.
 */
@Configuration
public class SsoPac4jConfig {

    @Bean
    @ConditionalOnMissingBean
    public Config pac4jConfig(ObjectProvider<Client> clientBeans) {
        List<Client> clients = clientBeans.orderedStream().collect(Collectors.toList());
        return clients.isEmpty() ? new Config() : new Config(new Clients("/callback", clients));
    }
}
