<!--
  Licensed to the Apache Software Foundation (ASF) under one or more
  contributor license agreements.  See the NOTICE file distributed with
  this work for additional information regarding copyright ownership.
  The ASF licenses this file to You under the Apache License, Version 2.0
  (the "License"); you may not use this file except in compliance with
  the License.  You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
-->
<script setup lang="ts">
import {
    cancelPyFlinkBuild,
    fetchPyFlinkBuild,
    fetchPyFlinkBuildStatus,
    fetchPyFlinkCheck,
} from '@/service/api/setting/pyflink'
import type { PyFlinkBuildStatus, PyFlinkCheckResult } from '@/service/api/setting/pyflink'
import { useIntervalFn } from '@vueuse/core'

defineOptions({ name: 'PyFlinkSetting' })

const { t } = useI18n()
const loading = ref(false)
const result = ref<PyFlinkCheckResult | null>(null)
const buildStatus = ref<PyFlinkBuildStatus | null>(null)

const form = reactive({
    pythonHome: '',
    venvDirectory: '.pyflink-venv',
    requirementsFile: '',
    pyflinkVersion: '',
})

const building = computed(() => buildStatus.value?.state === 'RUNNING')

const buildTitle = computed(() => {
    const status = buildStatus.value
    if (!status) return ''
    if (status.state === 'RUNNING') {
        return status.publishState === 'PUBLISHING'
            ? t('pyflink.publishing')
            : t('pyflink.buildRunning')
    }
    if (status.state === 'CANCELLED') return t('pyflink.buildCancelled')
    if (status.state === 'FAILED') return t('pyflink.buildFailed')
    return status.publishState === 'FAILED'
        ? t('pyflink.builtButPublishFailed')
        : t('pyflink.buildSuccess')
})

const buildAlertType = computed(() => {
    const status = buildStatus.value
    if (!status || status.state === 'RUNNING') return 'info'
    if (status.state === 'FAILED') return 'error'
    if (status.state === 'CANCELLED') return 'warning'
    return status.publishState === 'FAILED' ? 'warning' : 'success'
})

async function refreshBuildStatus() {
    const response = await fetchPyFlinkBuildStatus()
    if (!response.isSuccess) return
    buildStatus.value = response.data ?? null
    if (buildStatus.value?.state !== 'RUNNING') pause()
}

const { pause, resume } = useIntervalFn(refreshBuildStatus, 3000, { immediate: false })

async function handleCheck() {
    loading.value = true
    try {
        const response = await fetchPyFlinkCheck({
            pythonHome: form.pythonHome,
            venvDirectory: form.venvDirectory,
            requirementsFile: form.requirementsFile,
            pyflinkVersion: form.pyflinkVersion,
        })
        if (!response.isSuccess) throwApiFailure(response, t('sys.api.apiRequestFailed'))
        result.value = response.data ?? null
    } catch (error: any) {
        showCatchError(error, t('sys.api.apiRequestFailed'))
        result.value = null
    } finally {
        loading.value = false
    }
}

async function handleBuild() {
    try {
        const response = await fetchPyFlinkBuild({
            pythonHome: form.pythonHome,
            requirementsFile: form.requirementsFile,
            pyflinkVersion: form.pyflinkVersion,
            buildDirectory: '',
        })
        if (!response.isSuccess) throwApiFailure(response, t('sys.api.apiRequestFailed'))
        buildStatus.value = response.data ?? null
        resume()
    } catch (error: any) {
        showCatchError(error, t('sys.api.apiRequestFailed'))
    }
}

async function handleCancel() {
    try {
        const response = await cancelPyFlinkBuild()
        if (!response.isSuccess) throwApiFailure(response, t('sys.api.apiRequestFailed'))
    } catch (error: any) {
        showCatchError(error, t('sys.api.apiRequestFailed'))
    }
}

onMounted(async () => {
    const response = await fetchPyFlinkBuildStatus()
    if (!response.isSuccess) return
    buildStatus.value = response.data ?? null
    if (building.value) resume()
})

onUnmounted(() => pause())
</script>

<template>
    <n-card :title="t('pyflink.title')">
        <n-alert type="info" :show-icon="false" style="margin-bottom: 16px">
            {{ t('pyflink.hint') }}
        </n-alert>

        <n-form label-placement="left" label-width="160" :model="form">
            <n-form-item :label="t('pyflink.pythonHome')">
                <n-input v-model:value="form.pythonHome" placeholder="/opt/python3.11" />
            </n-form-item>
            <n-form-item :label="t('pyflink.venvDirectory')">
                <n-input v-model:value="form.venvDirectory" placeholder=".pyflink-venv" />
            </n-form-item>
            <n-form-item :label="t('pyflink.requirementsFile')">
                <n-input
                    v-model:value="form.requirementsFile"
                    placeholder="/path/to/requirements.txt"
                />
            </n-form-item>
            <n-form-item :label="t('pyflink.version')">
                <n-input v-model:value="form.pyflinkVersion" placeholder="1.20.1" />
            </n-form-item>
        </n-form>

        <n-space>
            <n-button type="primary" :loading="loading" @click="handleCheck">
                {{ t('pyflink.check') }}
            </n-button>
            <n-button
                type="primary"
                secondary
                :loading="building"
                :disabled="building"
                @click="handleBuild"
            >
                {{ t('pyflink.build') }}
            </n-button>
            <n-button v-if="building" type="error" secondary @click="handleCancel">
                {{ t('pyflink.cancel') }}
            </n-button>
        </n-space>

        <n-alert
            v-if="result"
            :type="result.pythonHomeValid ? 'success' : 'warning'"
            style="margin-top: 16px"
            :title="result.pythonHomeValid ? t('pyflink.valid') : t('pyflink.invalid')"
        >
            <p>{{ t('pyflink.pythonExecutable') }}: {{ result.pythonExecutable }}</p>
            <p>{{ t('pyflink.executableHint') }}: {{ result.submittedPythonExecutable }}</p>
            <p v-if="result.requirementsFile">
                {{ t('pyflink.requirementsFile') }}: {{ result.requirementsFile }} ({{
                    result.requirementsFilePresent ? t('pyflink.ready') : t('pyflink.missing')
                }})
            </p>
            <p>
                {{ t('pyflink.localArchive') }}: {{ result.localArchive }} ({{
                    result.localArchivePresent ? t('pyflink.ready') : t('pyflink.missing')
                }})
            </p>
            <p>
                {{ t('pyflink.remoteArchive') }}: {{ result.remoteArchive }} ({{
                    result.remoteArchivePresent ? t('pyflink.ready') : t('pyflink.missing')
                }})
            </p>
            <n-code :code="result.commands.join('\n')" language="bash" word-wrap />
        </n-alert>

        <n-alert
            v-if="buildStatus"
            :type="buildAlertType"
            style="margin-top: 16px"
            :title="buildTitle"
        >
            <p v-if="buildStatus.archive">{{ t('pyflink.archive') }}: {{ buildStatus.archive }}</p>
            <p v-if="buildStatus.remoteArchive">
                {{ t('pyflink.remoteArchive') }}: {{ buildStatus.remoteArchive }}
            </p>
            <p v-else-if="buildStatus.publishState === 'FAILED'">
                {{ t('pyflink.publishFailed') }}: {{ buildStatus.publishError }}
            </p>
            <p>{{ t('pyflink.executableHint') }}: {{ buildStatus.pythonExecutableHint }}</p>
            <p v-if="buildStatus.logFile">{{ t('pyflink.logFile') }}: {{ buildStatus.logFile }}</p>
            <p v-if="buildStatus.truncated">{{ t('pyflink.logsTruncated') }}</p>
            <n-code
                :code="buildStatus.logs.join('\n')"
                language="bash"
                word-wrap
                style="max-height: 320px; overflow: auto"
            />
        </n-alert>
    </n-card>
</template>
