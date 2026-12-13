<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Compass, Server } from 'lucide-vue-next'
import { adminApi, getApiBaseUrl, setAccessToken, setApiBaseUrl } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Input from '@/components/ui/Input.vue'
import Button from '@/components/ui/Button.vue'

const router = useRouter()
const username = ref('')
const password = ref('')
const apiBaseUrl = ref(getApiBaseUrl())
const showServer = ref(false)
const loading = ref(false)
const error = ref('')

async function submit() {
  error.value = ''
  loading.value = true
  try {
    setApiBaseUrl(apiBaseUrl.value)
    const session = await adminApi.login(username.value.trim(), password.value)
    setAccessToken(session.accessToken)
    router.push('/')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '登录失败'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="flex min-h-screen items-center justify-center bg-gradient-to-br from-slate-50 via-blue-50/40 to-teal-50/40 p-4">
    <Card class="w-full max-w-sm p-6">
      <div class="mb-6 flex items-center justify-between">
        <div class="flex items-center gap-2.5">
          <div class="flex h-9 w-9 items-center justify-center rounded-xl bg-primary text-primary-foreground">
            <Compass class="h-5 w-5" />
          </div>
          <h1 class="text-lg font-semibold">轻旅后台</h1>
        </div>
        <Button variant="ghost" size="icon" @click="showServer = !showServer">
          <Server class="h-4 w-4 text-muted-foreground" />
        </Button>
      </div>

      <form class="space-y-4" @submit.prevent="submit">
        <div v-if="showServer" class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">接口地址</label>
          <Input v-model="apiBaseUrl" placeholder="https://trip.prixz.fun" />
        </div>

        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">账号</label>
          <Input v-model="username" placeholder="用户名" />
        </div>

        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">密码</label>
          <Input v-model="password" type="password" placeholder="密码" />
        </div>

        <p v-if="error" class="text-xs font-medium text-destructive">{{ error }}</p>

        <Button type="submit" class="w-full" :disabled="loading || !username || !password">
          {{ loading ? '登录中…' : '登录' }}
        </Button>
      </form>
    </Card>
  </div>
</template>
