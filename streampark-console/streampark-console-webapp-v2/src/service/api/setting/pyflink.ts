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
    requirementsFile: string
    requirementsFilePresent: boolean
    submittedPythonExecutable: string
    localArchive: string
    localArchivePresent: boolean
    remoteArchive: string
    remoteArchivePresent: boolean
    commands: string[]
}

export interface PyFlinkBuildRequest {
    pythonHome: string
    requirementsFile: string
    pyflinkVersion: string
    buildDirectory: string
}

export type PyFlinkBuildState = 'RUNNING' | 'SUCCESS' | 'FAILED' | 'CANCELLED'

export type PyFlinkPublishState = 'NOT_STARTED' | 'PUBLISHING' | 'PUBLISHED' | 'FAILED'

export interface PyFlinkBuildStatus {
    id: number
    state: PyFlinkBuildState
    startedAt: number
    finishedAt: number
    archive: string | null
    pythonExecutableHint: string
    publishState: PyFlinkPublishState
    remoteArchive: string | null
    publishError: string | null
    logFile: string | null
    truncated: boolean
    logs: string[]
}

export function fetchPyFlinkCheck(data: PyFlinkCheckRequest) {
    return request.Post<PyFlinkCheckResult>('/flink/pyflink/check', data)
}

export function fetchPyFlinkBuild(data: PyFlinkBuildRequest) {
    return request.Post<PyFlinkBuildStatus>('/flink/pyflink/build', data)
}

export function fetchPyFlinkBuildStatus() {
    return request.Get<PyFlinkBuildStatus | null>('/flink/pyflink/build/status')
}

export function cancelPyFlinkBuild() {
    return request.Post<boolean>('/flink/pyflink/build/cancel', {})
}
