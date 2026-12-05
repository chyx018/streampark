/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import { request } from '../../http'

export interface PyFlinkCheckRequest {
    pythonHome: string
    venvDirectory: string
    requirementsFile: string
    pyflinkVersion: string
}

export interface PyFlinkCheckResult {
    pythonHomeValid: boolean
    pythonExecutable: string
    venvDirectory: string
    commands: string[]
}

export interface PyFlinkBuildResult {
    success: boolean
    archive: string | null
    logs: string[]
}

export function fetchPyFlinkCheck(data: PyFlinkCheckRequest) {
    return request.Post<PyFlinkCheckResult>('/flink/pyflink/check', data)
}

export function fetchPyFlinkBuild(data: {
    pythonHome: string
    requirementsFile: string
    pyflinkVersion: string
    buildDirectory: string
}) {
    return request.Post<PyFlinkBuildResult>('/flink/pyflink/build', data)
}
