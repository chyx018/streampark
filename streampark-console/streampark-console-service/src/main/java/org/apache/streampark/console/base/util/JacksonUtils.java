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

package org.apache.streampark.console.base.util;

import org.apache.streampark.common.util.DateUtils;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.text.SimpleDateFormat;
import java.util.Map;

/** Serialization utils */
public final class JacksonUtils {

    private JacksonUtils() {
    }

    private static final ObjectMapper MAPPER;

    static {
        MAPPER = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS)
            .defaultDateFormat(new SimpleDateFormat(DateUtils.fullFormat()))
            .build();
    }

    public static <T> T read(String json, Class<T> clazz) throws JacksonException {
        return MAPPER.readValue(json, clazz);
    }

    public static <T> T read(String json, TypeReference<T> typeReference) throws JacksonException {
        return MAPPER.readValue(json, typeReference);
    }

    public static String write(Object object) throws JacksonException {
        return MAPPER.writeValueAsString(object);
    }

    public static boolean isValidJson(String jsonStr) {
        try {
            JsonNode jsonNode = MAPPER.readTree(jsonStr);
            return true;
        } catch (JacksonException e) {
            return false;
        }
    }

    public static Map<String, String> toMap(String jsonStr) throws JacksonException {
        return (Map<String, String>) MAPPER.readValue(jsonStr, Map.class);
    }
}
