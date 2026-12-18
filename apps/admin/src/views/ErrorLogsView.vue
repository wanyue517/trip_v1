<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RefreshCw, Search, CheckCircle2, EyeOff, AlertTriangle } from 'lucide-vue-next'
import { api } from '@/lib/api'
import { dictLabel, dictVariant } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import Select from '@/components/ui/Select.vue'
import Badge from '@/components/ui/Badge.vue'
import Drawer from '@/components/ui/Drawer.vue'

interface ErrorLogItem {
  id: string
  source: string
  level: string
  module: string
  errorCode: string
  message: string
  stackTrace: string
  requestPath: string
  conversationId: string
  userId: string
  clientInfo: string
  status: string
  resolvedNote: string
  createdAt: string
}

const loading = ref(false)
const items = ref<ErrorLogItem[]>([])
const summary = ref({ openTotal: 0, backendOpen: 0, iosOpen: 0, returned: 0 })

const filterSource = ref('ALL')
const filterModule = ref('ALL')
const filterStatus = ref('OPEN')
const keyword = ref('')

const drawerOpen = ref(false)
const selected = ref<ErrorLogItem | null>(null)
const resolveNote = ref('')
const saving = ref(false)

const sourceOptions = [
  { value: 'ALL', label: '全部来源' },
  { value: 'BACKEND', label: '后端服务' },
  { value: 'IOS_APP', label: 'iOS 客户端' }
]

const moduleOptions = [
  { value: 'ALL', label: '全部模块' },
  { value: 'ROUTE_PLAN', label: '路线规划引擎' },
  { value: 'SSE_STREAM', label: '流式对话通道' },
  { value: 'AI_CHAT', label: 'AI 对话' },
  { value: 'CLIENT_DECODE', label: '客户端解码/网络' },
  { value: 'FARE_API', label: '实时票价接口' },
  { value: 'SYSTEM', label: '系统通用' }
]

const statusOptions = [
  { value: 'ALL', label: '全部状态' },
  { value: 'OPEN', label: '待处理' },
  { value: 'RESOLVED', label: '已排查' },
  { value: 'IGNORED', label: '已忽略' }
]

async function loadLogs() {
  loading.value = true
  try {
    const params = new URLSearchParams()
    if (filterSource.value !== 'ALL') params.set('source', filterSource.value)
    if (filterModule.value !== 'ALL') params.set('module', filterModule.value)
    if (filterStatus.value !== 'ALL') params.set('status', filterStatus.value)
    if (keyword.value.trim()) params.set('keyword', keyword.value.trim())
    const data = await api<{ items: ErrorLogItem[]; summary: typeof summary.value }>(
      `/api/v1/admin/error-logs?${params.toString()}`
    )
    items.value = data.items || []
    summary.value = data.summary || { openTotal: 0, backendOpen: 0, iosOpen: 0, returned: 0 }
  } finally {
    loading.value = false
  }
}

function openDetail(item: ErrorLogItem) {
  selected.value = item
  resolveNote.value = item.resolvedNote || ''
  drawerOpen.value = true
}

async function markStatus(id: string, status: 'RESOLVED' | 'IGNORED' | 'OPEN') {
  saving.value = true
  try {
    const updated = await api<ErrorLogItem>(`/api/v1/admin/error-logs/${id}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status, resolvedNote: resolveNote.value })
    })
    if (selected.value?.id === id) {
      selected.value = updated
    }
    await loadLogs()
  } finally {
    saving.value = false
  }
}

function formatTime(iso: string) {
  if (!iso) return '-'
  return iso.replace('T', ' ').slice(0, 19)
}

onMounted(loadLogs)
</script>

<template>
  <div class="space-y-5">
    <!-- Summary KPI Row -->
    <div class="grid grid-cols-1 gap-4 sm:grid-cols-3">
      <Card class="p-4">
        <div class="text-xs text-slate-500">待处理异常总数</div>
        <div class="mt-1 flex items-center gap-2 text-2xl font-bold text-rose-600">
          <AlertTriangle class="h-5 w-5" />
          {{ summary.openTotal }}
        </div>
      </Card>
      <Card class="p-4">
        <div class="text-xs text-slate-500">后端待处理</div>
        <div class="mt-1 text-2xl font-bold text-slate-900">{{ summary.backendOpen }}</div>
      </Card>
      <Card class="p-4">
        <div class="text-xs text-slate-500">iOS 端待处理</div>
        <div class="mt-1 text-2xl font-bold text-indigo-600">{{ summary.iosOpen }}</div>
      </Card>
    </div>

    <!-- Filter Bar -->
    <Card class="p-4">
      <div class="flex flex-wrap items-center gap-3">
        <div class="w-36">
          <Select v-model="filterSource" :options="sourceOptions" @update:modelValue="loadLogs" />
        </div>
        <div class="w-44">
          <Select v-model="filterModule" :options="moduleOptions" @update:modelValue="loadLogs" />
        </div>
        <div class="w-36">
          <Select v-model="filterStatus" :options="statusOptions" @update:modelValue="loadLogs" />
        </div>
        <div class="min-w-[220px] flex-1">
          <Input v-model="keyword" placeholder="搜索报错信息、接口路径、错误码…" @keyup.enter="loadLogs" />
        </div>
        <Button variant="default" @click="loadLogs" :disabled="loading">
          <Search class="mr-1.5 h-4 w-4" />
          查询
        </Button>
        <Button variant="outline" @click="loadLogs" :disabled="loading">
          <RefreshCw class="mr-1.5 h-4 w-4" :class="{ 'animate-spin': loading }" />
          刷新
        </Button>
      </div>
    </Card>

    <!-- Error Table -->
    <Card class="overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-sm">
          <thead class="border-b border-slate-200 bg-slate-50/80 text-xs text-slate-500">
            <tr>
              <th class="px-4 py-3 font-medium">时间</th>
              <th class="px-4 py-3 font-medium">来源</th>
              <th class="px-4 py-3 font-medium">模块</th>
              <th class="px-4 py-3 font-medium">异常摘要</th>
              <th class="px-4 py-3 font-medium">路径 / 会话</th>
              <th class="px-4 py-3 font-medium">状态</th>
              <th class="px-4 py-3 text-right font-medium">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr
              v-for="row in items"
              :key="row.id"
              class="cursor-pointer transition-colors hover:bg-slate-50"
              @click="openDetail(row)"
            >
              <td class="whitespace-nowrap px-4 py-3 text-xs text-slate-500">{{ formatTime(row.createdAt) }}</td>
              <td class="whitespace-nowrap px-4 py-3">
                <Badge :variant="dictVariant('ERROR_SOURCE', row.source)">
                  {{ dictLabel('ERROR_SOURCE', row.source) }}
                </Badge>
              </td>
              <td class="whitespace-nowrap px-4 py-3">
                <Badge :variant="dictVariant('ERROR_MODULE', row.module)">
                  {{ dictLabel('ERROR_MODULE', row.module) }}
                </Badge>
              </td>
              <td class="max-w-md truncate px-4 py-3 font-medium text-slate-800">{{ row.message }}</td>
              <td class="max-w-xs truncate px-4 py-3 text-xs text-slate-500">
                {{ row.requestPath || (row.conversationId ? `会话 ${row.conversationId}` : '-') }}
              </td>
              <td class="whitespace-nowrap px-4 py-3">
                <Badge :variant="dictVariant('ERROR_STATUS', row.status)">
                  {{ dictLabel('ERROR_STATUS', row.status) }}
                </Badge>
              </td>
              <td class="whitespace-nowrap px-4 py-3 text-right" @click.stop>
                <Button size="sm" variant="outline" @click="openDetail(row)">详情</Button>
              </td>
            </tr>
            <tr v-if="!loading && items.length === 0">
              <td colspan="7" class="px-4 py-12 text-center text-sm text-slate-400">暂无异常记录</td>
            </tr>
          </tbody>
        </table>
      </div>
    </Card>

    <!-- Detail Drawer -->
    <Drawer v-model:open="drawerOpen" title="异常详情与堆栈">
      <div v-if="selected" class="space-y-4">
        <div class="flex flex-wrap items-center gap-2">
          <Badge :variant="dictVariant('ERROR_SOURCE', selected.source)">
            {{ dictLabel('ERROR_SOURCE', selected.source) }}
          </Badge>
          <Badge :variant="dictVariant('ERROR_MODULE', selected.module)">
            {{ dictLabel('ERROR_MODULE', selected.module) }}
          </Badge>
          <Badge :variant="dictVariant('ERROR_STATUS', selected.status)">
            {{ dictLabel('ERROR_STATUS', selected.status) }}
          </Badge>
          <span class="text-xs text-slate-500">{{ formatTime(selected.createdAt) }}</span>
        </div>

        <div class="rounded-lg border border-rose-200 bg-rose-50/70 p-3 text-sm font-medium text-rose-900">
          {{ selected.message }}
        </div>

        <div class="grid grid-cols-2 gap-3 rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs">
          <div><span class="text-slate-400">错误码：</span>{{ selected.errorCode || '-' }}</div>
          <div><span class="text-slate-400">会话 ID：</span>{{ selected.conversationId || '-' }}</div>
          <div class="col-span-2"><span class="text-slate-400">请求路径：</span>{{ selected.requestPath || '-' }}</div>
          <div class="col-span-2" v-if="selected.clientInfo"><span class="text-slate-400">客户端环境：</span>{{ selected.clientInfo }}</div>
        </div>

        <div v-if="selected.stackTrace">
          <div class="mb-1.5 text-xs font-medium text-slate-600">堆栈 / 原始详情</div>
          <pre class="max-h-72 overflow-auto rounded-lg bg-slate-900 p-3 text-xs leading-relaxed text-slate-100">{{ selected.stackTrace }}</pre>
        </div>

        <div class="space-y-2 border-t border-slate-200 pt-3">
          <div class="text-xs font-medium text-slate-600">排查备注</div>
          <Input v-model="resolveNote" placeholder="记录定位原因或修复版本…" />
          <div class="flex gap-2 pt-1">
            <Button variant="default" :disabled="saving" @click="markStatus(selected.id, 'RESOLVED')">
              <CheckCircle2 class="mr-1.5 h-4 w-4" />
              标记已排查
            </Button>
            <Button variant="outline" :disabled="saving" @click="markStatus(selected.id, 'IGNORED')">
              <EyeOff class="mr-1.5 h-4 w-4" />
              忽略
            </Button>
          </div>
        </div>
      </div>
    </Drawer>
  </div>
</template>
