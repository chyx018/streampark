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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Names and retention policy for published PyFlink venv archive history. */
public final class VenvArchiveVersions {

    public static final String LIVE_NAME = "venv.zip";
    public static final int DEFAULT_KEEP = 3;

    private static final Pattern HISTORY = Pattern.compile("^venv-(\\d+)\\.zip$");

    private VenvArchiveVersions() {
    }

    public static String historyName(long buildId) {
        return "venv-" + buildId + ".zip";
    }

    /**
     * Returns historical archive names to delete, keeping only the newest {@code keep} builds.
     * The live archive name and unrelated files are never returned.
     */
    public static List<String> expired(List<String> names, int keep) {
        List<Version> versions = new ArrayList<>();
        for (String name : names) {
            Matcher matcher = HISTORY.matcher(name);
            if (matcher.matches()) {
                versions.add(new Version(name, Long.parseLong(matcher.group(1))));
            }
        }
        versions.sort(Comparator.comparingLong(Version::buildId).reversed());
        List<String> result = new ArrayList<>();
        int limit = Math.max(0, keep);
        for (int i = limit; i < versions.size(); i++) {
            result.add(versions.get(i).name);
        }
        return result;
    }

    private static final class Version {

        private final String name;
        private final long buildId;

        private Version(String name, long buildId) {
            this.name = name;
            this.buildId = buildId;
        }

        private long buildId() {
            return buildId;
        }
    }
}
