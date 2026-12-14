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

import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;

import org.junit.jupiter.api.Test;
import org.springframework.util.AntPathMatcher;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShiroConfigTest {

    private static final String[] AUTHENTICATED_APIS = {
            "/resource/upload", "/resource/add", "/resource/list", "/resource/delete"
    };

    @Test
    void noAnonymousChainMayShadowTheResourceApis() {
        ShiroConfig config = new ShiroConfig();
        ShiroFilterFactoryBean factory =
            config.shiroFilterFactoryBean(new DefaultSecurityManager());
        Map<String, String> chains = factory.getFilterChainDefinitionMap();
        assertThat(chains).containsEntry("/resource/**", "jwt");

        Map<String, String> ordered = new LinkedHashMap<>(chains);
        AntPathMatcher matcher = new AntPathMatcher();
        for (String api : AUTHENTICATED_APIS) {
            for (Map.Entry<String, String> chain : ordered.entrySet()) {
                if (matcher.match(chain.getKey(), api)) {
                    assertThat(chain.getValue())
                        .as("%s must be authenticated by the jwt filter", api)
                        .isEqualTo("jwt");
                    break;
                }
            }
        }
    }
}
