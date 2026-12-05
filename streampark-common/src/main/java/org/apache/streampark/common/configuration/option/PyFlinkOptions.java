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

package org.apache.streampark.common.configuration.option;

import org.apache.streampark.common.configuration.ConfigOption;
import org.apache.streampark.common.configuration.ConfigOptions;

/** Configuration options for first-class PyFlink job lifecycle support. */
public final class PyFlinkOptions {

    private PyFlinkOptions() {
    }

    /** Python installation home used to create virtual environments for PyFlink jobs. */
    public static final ConfigOption<String> PYTHON_HOME =
        ConfigOptions.key("streampark.pyflink.python-home")
            .stringType()
            .defaultValue("")
            .withDescription("Python installation home used to create PyFlink virtual environments.")
            .build();

    /** Whether a virtual environment should be built for every PyFlink job. */
    public static final ConfigOption<Boolean> VENV_ENABLED =
        ConfigOptions.key("streampark.pyflink.venv-enabled")
            .booleanType()
            .defaultValue(true)
            .withDescription("Whether to build an isolated virtual environment for PyFlink jobs.")
            .build();

    /** Optional requirements file consumed by pip when building the virtual environment. */
    public static final ConfigOption<String> REQUIREMENTS_FILE =
        ConfigOptions.key("streampark.pyflink.requirements-file")
            .stringType()
            .defaultValue("")
            .withDescription("Path to a pip requirements file used when building PyFlink environments.")
            .build();

    /** Optional PyFlink version pinned into the virtual environment. */
    public static final ConfigOption<String> PYFLINK_VERSION =
        ConfigOptions.key("streampark.pyflink.version")
            .stringType()
            .defaultValue("")
            .withDescription("PyFlink version to install into the virtual environment.")
            .build();
}
