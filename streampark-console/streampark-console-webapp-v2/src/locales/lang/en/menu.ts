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
export default {
    system: {
        menu: 'System',
        user: 'User Management',
        role: 'Role Management',
        token: 'Token Management',
        team: 'Team Management',
        member: 'Member Management',
    },
    resource: {
        menu: 'Resources',
        project: 'Projects',
        upload: 'Uploads',
        variable: 'Variables',
    },
    flink: {
        application: 'Applications',
        flinkHome: 'Flink Home',
        flinkCluster: 'Clusters',
    },
    spark: {
        application: 'Applications',
        sparkHome: 'Spark Home',
        createApplication: 'Create Application',
        updateApplication: 'Update Application',
        applicationDetail: 'Application Detail',
    },
    setting: {
        menu: 'Settings',
        system: 'Environments',
        alarm: 'Alarms',
        externalLink: 'External Link',
        yarnQueue: 'Yarn Queue',
        flinkGateway: 'Flink Gateway',
        pyflink: 'PyFlink Environment',
    },
    pyflink: {
        title: 'PyFlink Environment',
        hint: 'Register a Python environment, preview the venv commands, and build the archive used by PyFlink jobs.',
        pythonHome: 'Python Home',
        venvDirectory: 'Virtual Environment Directory',
        requirementsFile: 'requirements.txt',
        version: 'PyFlink Version',
        check: 'Validate and Generate Commands',
        build: 'Build venv',
        cancel: 'Cancel build',
        buildSuccess: 'venv built successfully',
        buildFailed: 'venv build failed',
        buildCancelled: 'venv build cancelled',
        buildRunning: 'Building the virtual environment...',
        publishing: 'Publishing the archive to the remote workspace...',
        archive: 'venv archive',
        localArchive: 'Local archive',
        remoteArchive: 'Remote archive',
        ready: 'ready',
        missing: 'missing',
        publishFailed: 'Publish failed',
        builtButPublishFailed: 'venv built, but publishing to the remote workspace failed',
        executableHint: 'Job python.executable',
        logFile: 'Build log file',
        logsTruncated: 'Older output was truncated',
        valid: 'Python Home is valid',
        invalid: 'Python Home is invalid',
        pythonExecutable: 'Python Executable',
    },
    page: {
        appAdd: 'Add Application',
        appDetail: 'Application Detail',
        appEditFlink: 'Edit Flink Application',
        appEditStreamPark: 'Edit StreamPark Application',
        clusterAdd: 'Add Cluster',
        clusterEdit: 'Edit Cluster',
        projectAdd: 'Add Project',
        projectEdit: 'Edit Project',
        variableDependApps: 'Dependent Applications',
    },
}
