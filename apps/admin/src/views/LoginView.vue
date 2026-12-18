<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { CompassOutlined, UserOutlined, LockOutlined, SettingOutlined } from '@ant-design/icons-vue'
import { adminApi, getApiBaseUrl, setAccessToken, setApiBaseUrl } from '@/lib/api'

const router = useRouter()
const form = ref({
  username: '',
  password: ''
})
const apiBaseUrl = ref(getApiBaseUrl())
const showServer = ref(false)
const loading = ref(false)

async function submit() {
  if (!form.value.username.trim() || !form.value.password) {
    message.warning('请输入账号与密码')
    return
  }
  loading.value = true
  try {
    setApiBaseUrl(apiBaseUrl.value)
    const session = await adminApi.login(form.value.username.trim(), form.value.password)
    setAccessToken(session.accessToken)
    message.success('登录成功')
    router.push('/')
  } catch (e) {
    message.error(e instanceof Error ? e.message : '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="flex min-h-screen items-center justify-center bg-gradient-to-br from-slate-900 via-slate-800 to-blue-950 p-4">
    <a-card class="w-full max-w-sm shadow-2xl" :bordered="false">
      <div class="mb-6 flex items-center justify-between">
        <div class="flex items-center gap-3">
          <div class="flex h-10 w-10 items-center justify-center rounded-xl bg-blue-600 text-white shadow">
            <CompassOutlined class="text-xl" />
          </div>
          <div>
            <div class="text-lg font-semibold text-slate-900">轻旅数据控制台</div>
            <div class="text-xs text-slate-500">QingLv Admin</div>
          </div>
        </div>
        <a-tooltip title="接口地址">
          <a-button type="text" shape="circle" @click="showServer = !showServer">
            <template #icon><SettingOutlined /></template>
          </a-button>
        </a-tooltip>
      </div>

      <a-form layout="vertical" :model="form" @finish="submit">
        <a-form-item v-if="showServer" label="接口地址">
          <a-input v-model:value="apiBaseUrl" placeholder="https://trip.prixz.fun" />
        </a-form-item>

        <a-form-item label="账号">
          <a-input v-model:value="form.username" size="large" placeholder="用户名" autocomplete="username">
            <template #prefix><UserOutlined class="text-slate-400" /></template>
          </a-input>
        </a-form-item>

        <a-form-item label="密码">
          <a-input-password v-model:value="form.password" size="large" placeholder="密码" autocomplete="current-password">
            <template #prefix><LockOutlined class="text-slate-400" /></template>
          </a-input-password>
        </a-form-item>

        <a-button type="primary" html-type="submit" size="large" block :loading="loading" class="mt-2">
          登录
        </a-button>
      </a-form>
    </a-card>
  </div>
</template>
