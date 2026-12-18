<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  SearchOutlined,
  ReloadOutlined,
  CheckCircleOutlined,
  EyeInvisibleOutlined,
  WarningOutlined
} from '@ant-design/icons-vue'
import { api } from '@/lib/api'
import DictTag from '@/components/DictTag.vue'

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

const columns = [
  {
    title: '时间',
    key: 'createdAt',
    width: 165,
    sorter: (a: ErrorLogItem, b: ErrorLogItem) => (a.createdAt || '').localeCompare(b.createdAt || '')
  },
  {
    title: '来源',
    key: 'source',
    width: 105,
    sorter: (a: ErrorLogItem, b: ErrorLogItem) => (a.source || '').localeCompare(b.source || '')
  },
  {
    title: '模块',
    key: 'module',
    width: 135,
    sorter: (a: ErrorLogItem, b: ErrorLogItem) => (a.module || '').localeCompare(b.module || '')
  },
  { title: '异常摘要', dataIndex: 'message', key: 'message', ellipsis: true },
  { title: '路径 / 会话', key: 'path', width: 200, ellipsis: true },
  {
    title: '状态',
    key: 'status',
    width: 90,
    sorter: (a: ErrorLogItem, b: ErrorLogItem) => (a.status || '').localeCompare(b.status || '')
  },
  { title: '操作', key: 'action', width: 80, fixed: 'right' as const }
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
    if (selected.value?.id === id) selected.value = updated
    message.success(status === 'RESOLVED' ? '已标记排查' : '已忽略该异常')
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
  <div class="space-y-4">
    <a-row :gutter="[16, 16]">
      <a-col :xs="24" :sm="8">
        <a-card size="small">
          <a-statistic title="待处理异常总数" :value="summary.openTotal" :value-style="{ color: '#e11d48' }">
            <template #prefix><WarningOutlined /></template>
          </a-statistic>
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="8">
        <a-card size="small">
          <a-statistic title="后端待处理" :value="summary.backendOpen" />
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="8">
        <a-card size="small">
          <a-statistic title="iOS 端待处理" :value="summary.iosOpen" :value-style="{ color: '#4f46e5' }" />
        </a-card>
      </a-col>
    </a-row>

    <a-card size="small">
      <a-space wrap>
        <a-select v-model:value="filterSource" :options="sourceOptions" style="width: 130px" @change="loadLogs" />
        <a-select v-model:value="filterModule" :options="moduleOptions" style="width: 160px" @change="loadLogs" />
        <a-select v-model:value="filterStatus" :options="statusOptions" style="width: 120px" @change="loadLogs" />
        <a-input
          v-model:value="keyword"
          placeholder="搜索报错信息、接口路径、错误码…"
          style="width: 260px"
          allow-clear
          @press-enter="loadLogs"
        />
        <a-button type="primary" :loading="loading" @click="loadLogs">
          <template #icon><SearchOutlined /></template>
          查询
        </a-button>
        <a-button :loading="loading" @click="loadLogs">
          <template #icon><ReloadOutlined /></template>
          刷新
        </a-button>
      </a-space>
    </a-card>

    <a-card size="small" :body-style="{ padding: '0' }">
      <a-table
        :columns="columns"
        :data-source="items"
        :loading="loading"
        :scroll="{ x: 960 }"
        row-key="id"
        size="middle"
        :pagination="{ pageSize: 20, showSizeChanger: true, showTotal: (t: number) => `共 ${t} 条` }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'createdAt'">
            <span class="font-mono text-xs text-slate-500">{{ formatTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'source'">
            <DictTag dict-type="ERROR_SOURCE" :code="record.source" />
          </template>
          <template v-else-if="column.key === 'module'">
            <DictTag dict-type="ERROR_MODULE" :code="record.module" />
          </template>
          <template v-else-if="column.key === 'path'">
            <span class="text-xs text-slate-500">
              {{ record.requestPath || (record.conversationId ? `会话 ${record.conversationId}` : '-') }}
            </span>
          </template>
          <template v-else-if="column.key === 'status'">
            <DictTag dict-type="ERROR_STATUS" :code="record.status" />
          </template>
          <template v-else-if="column.key === 'action'">
            <a-button type="link" size="small" @click="openDetail(record)">详情</a-button>
          </template>
        </template>
      </a-table>
    </a-card>

    <a-drawer v-model:open="drawerOpen" title="异常详情与堆栈" width="640">
      <div v-if="selected" class="space-y-4">
        <a-space wrap>
          <DictTag dict-type="ERROR_SOURCE" :code="selected.source" />
          <DictTag dict-type="ERROR_MODULE" :code="selected.module" />
          <DictTag dict-type="ERROR_STATUS" :code="selected.status" />
          <span class="font-mono text-xs text-slate-500">{{ formatTime(selected.createdAt) }}</span>
        </a-space>

        <a-alert type="error" :message="selected.message" show-icon />

        <a-descriptions bordered size="small" :column="2">
          <a-descriptions-item label="错误码">{{ selected.errorCode || '-' }}</a-descriptions-item>
          <a-descriptions-item label="会话 ID">{{ selected.conversationId || '-' }}</a-descriptions-item>
          <a-descriptions-item label="请求路径" :span="2">{{ selected.requestPath || '-' }}</a-descriptions-item>
          <a-descriptions-item v-if="selected.clientInfo" label="客户端环境" :span="2">
            {{ selected.clientInfo }}
          </a-descriptions-item>
        </a-descriptions>

        <div v-if="selected.stackTrace">
          <div class="mb-1.5 text-xs font-medium text-slate-600">堆栈 / 原始详情</div>
          <pre class="max-h-72 overflow-auto rounded-lg bg-slate-900 p-3 text-xs leading-relaxed text-slate-100">{{ selected.stackTrace }}</pre>
        </div>

        <a-divider />

        <a-form layout="vertical">
          <a-form-item label="排查备注">
            <a-input v-model:value="resolveNote" placeholder="记录定位原因或修复版本…" />
          </a-form-item>
          <a-space>
            <a-button type="primary" :loading="saving" @click="markStatus(selected.id, 'RESOLVED')">
              <template #icon><CheckCircleOutlined /></template>
              标记已排查
            </a-button>
            <a-button :loading="saving" @click="markStatus(selected.id, 'IGNORED')">
              <template #icon><EyeInvisibleOutlined /></template>
              忽略
            </a-button>
          </a-space>
        </a-form>
      </div>
    </a-drawer>
  </div>
</template>
