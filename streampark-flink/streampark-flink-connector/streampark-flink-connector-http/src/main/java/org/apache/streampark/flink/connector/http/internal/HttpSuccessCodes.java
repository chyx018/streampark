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

package org.apache.streampark.flink.connector.http.internal;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntPredicate;

/** Resolves which HTTP status codes count as a successful sink write. */
final class HttpSuccessCodes {

    static final String SUCCESS_CODES_KEY = "http.sink.success-codes";

    private HttpSuccessCodes() {
    }

    static IntPredicate parse(String value) {
        if (value == null || value.trim().isEmpty()) {
            return code -> code >= 200 && code < 300;
        }
        Set<Integer> codes = new HashSet<>();
        for (String item : value.split(",", -1)) {
            String token = item.trim();
            if (!token.matches("[1-5][0-9]{2}")) {
                throw new IllegalArgumentException(
                    "Invalid " + SUCCESS_CODES_KEY + ": expected HTTP status codes, got " + token);
            }
            codes.add(Integer.parseInt(token));
        }
        return codes::contains;
    }
}
