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
import { fetchPyFlinkBuild, fetchPyFlinkCheck } from '@/service/api/setting/pyflink'
import type { PyFlinkBuildResult, PyFlinkCheckResult } from '@/service/api/setting/pyflink'

defineOptions({ name: 'PyFlinkSetting' })

const { t } = useI18n()
const loading = ref(false)
const building = ref(false)
const result = ref<PyFlinkCheckResult | null>(null)
const buildResult = ref<PyFlinkBuildResult | null>(null)

const form = reactive({
    pythonHome: '',
    venvDirectory: '.pyflink-venv',
    requirementsFile: '',
    pyflinkVersion: '',
    venvEnabled: true,
})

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
    building.value = true
    try {
        const response = await fetchPyFlinkBuild({
            pythonHome: form.pythonHome,
            requirementsFile: form.requirementsFile,
            pyflinkVersion: form.pyflinkVersion,
            buildDirectory: '',
        })
        if (!response.isSuccess) throwApiFailure(response, t('sys.api.apiRequestFailed'))
        buildResult.value = response.data ?? null
    } catch (error: any) {
        showCatchError(error, t('sys.api.apiRequestFailed'))
        buildResult.value = null
    } finally {
        building.value = false
    }
}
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
                <n-input v-model:value="form.requirementsFile" placeholder="/path/to/requirements.txt" />
            </n-form-item>
            <n-form-item :label="t('pyflink.version')">
                <n-input v-model:value="form.pyflinkVersion" placeholder="1.20.1" />
            </n-form-item>
            <n-form-item :label="t('pyflink.venvEnabled')">
                <n-switch v-model:value="form.venvEnabled" />
            </n-form-item>
        </n-form>

        <n-space>
            <n-button type="primary" :loading="loading" @click="handleCheck">
                {{ t('pyflink.check') }}
            </n-button>
            <n-button type="primary" secondary :loading="building" @click="handleBuild">
                {{ t('pyflink.build') }}
            </n-button>
        </n-space>

        <n-alert
            v-if="result"
            :type="result.pythonHomeValid ? 'success' : 'warning'"
            style="margin-top: 16px"
            :title="result.pythonHomeValid ? t('pyflink.valid') : t('pyflink.invalid')"
        >
            <p>{{ t('pyflink.pythonExecutable') }}: {{ result.pythonExecutable }}</p>
            <n-code :code="result.commands.join('\n')" language="bash" word-wrap />
        </n-alert>

        <n-alert
            v-if="buildResult"
            :type="buildResult.success ? 'success' : 'error'"
            style="margin-top: 16px"
            :title="buildResult.success ? t('pyflink.buildSuccess') : t('pyflink.buildFailed')"
        >
            <p v-if="buildResult.archive">{{ t('pyflink.archive') }}: {{ buildResult.archive }}</p>
            <n-code :code="buildResult.logs.join('\n')" language="bash" word-wrap />
        </n-alert>
    </n-card>
</template>
