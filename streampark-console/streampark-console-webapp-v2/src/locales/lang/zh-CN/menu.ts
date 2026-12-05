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
        menu: '系统管理',
        user: '用户管理',
        role: '角色管理',
        token: '秘钥管理',
        team: '团队管理',
        member: '成员管理',
    },
    resource: {
        menu: '资源中心',
        project: '项目管理',
        upload: '资源上传',
        variable: '变量管理',
    },
    flink: {
        application: '作业管理',
        flinkHome: 'Flink 版本',
        flinkCluster: '集群管理',
    },
    spark: {
        application: '作业管理',
        sparkHome: 'Spark 版本',
        createApplication: '创建作业',
        updateApplication: '更新作业',
        applicationDetail: '作业详情',
    },
    setting: {
        menu: '设置中心',
        system: '环境设置',
        alarm: '告警设置',
        externalLink: '扩展链接',
        yarnQueue: 'Yarn 队列',
        flinkGateway: 'Flink 网关',
        pyflink: 'PyFlink 环境',
    },
    pyflink: {
        title: 'PyFlink 环境',
        hint: '登记 Python 环境、预览 venv 命令，并构建 PyFlink 作业使用的 venv 归档。',
        pythonHome: 'Python Home',
        venvDirectory: '虚拟环境目录',
        requirementsFile: 'requirements.txt',
        version: 'PyFlink 版本',
        check: '校验并生成命令',
        build: '构建 venv',
        cancel: '取消构建',
        buildSuccess: 'venv 构建成功',
        buildFailed: 'venv 构建失败',
        buildCancelled: 'venv 构建已取消',
        buildRunning: '正在构建虚拟环境...',
        publishing: '正在发布归档到远端 workspace...',
        archive: 'venv 归档',
        localArchive: '本地归档',
        remoteArchive: '远端归档',
        ready: '已就绪',
        missing: '缺失',
        publishFailed: '发布失败',
        builtButPublishFailed: 'venv 构建成功，但发布到远端 workspace 失败',
        executableHint: '作业 python.executable 应设为',
        logFile: '构建日志文件',
        logsTruncated: '较早的输出已被截断',
        valid: 'Python Home 可用',
        invalid: 'Python Home 无效',
        pythonExecutable: 'Python 可执行文件',
    },
    page: {
        appAdd: '新增作业',
        appDetail: '作业详情',
        appEditFlink: '编辑 Flink 作业',
        appEditStreamPark: '编辑 StreamPark 作业',
        clusterAdd: '新增集群',
        clusterEdit: '编辑集群',
        projectAdd: '新增项目',
        projectEdit: '编辑项目',
        variableDependApps: '依赖应用',
    },
}
