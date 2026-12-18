<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RefreshCw, Search, Activity, Clock, Cpu, ShieldAlert, Wrench } from 'lucide-vue-next'
import { adminApi, type AiTurnTraceItem } from '@/lib/api'
import { dictLabel } from '@/lib/dict'
import Button from '@/components/ui/Button.vue'
import Card from '@/components/ui/Card.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'
import Select from '@/components/ui/Select.vue'
import StructuredJsonView from '@/components/StructuredJsonView.vue'

const modeOptions = [
  { value: '', label: '全部意图模式' },
  { value: 'DISCOVER_DESTINATION', label: '目的地发现' },
  { value: 'PLAN_OR_REFINE', label: '路线规划' },
  { value: 'INSIST_PLAN', label: '坚持规划' },
  { value: 'TRAVEL_QA', label: '旅行问答' },
  { value: 'CASUAL_CHAT', label: '闲聊对话' },
  { value: 'UNSUPPORTED', label: '暂不支持' }
]
const statusOptions = [
  { value: '', label: '全部状态' },
  { value: 'SUCCESS', label: '成功' },
  { value: 'FALLBACK', label: '降级兜底' },
  { value: 'ERROR', label: '报错' }
]

const traces = ref<AiTurnTraceItem[]>([])
const loading = ref(false)
const error = ref('')
const filterMode = ref('')
const filterStatus = ref('')
const keyword = ref('')
const sortBy = ref('TIME_DESC')
const traceSortOptions = [
  { value: 'TIME_DESC', label: '按时间最新' },
  { value: 'LATENCY_DESC', label: '按耗时从高到低' },
  { value: 'LATENCY_ASC', label: '按耗时从低到高' },
  { value: 'MODE_ASC', label: '按意图模式排序' }
]
const sortedTraces = computed(() => {
  return [...traces.value].sort((a, b) => {
    switch (sortBy.value) {
      case 'LATENCY_DESC':
        return (b.totalLatencyMs ?? 0) - (a.totalLatencyMs ?? 0)
      case 'LATENCY_ASC':
        return (a.totalLatencyMs ?? 0) - (b.totalLatencyMs ?? 0)
      case 'MODE_ASC':
        return (a.intentMode || '').localeCompare(b.intentMode || '')
      default:
        return (b.createdAt || '').localeCompare(a.createdAt || '')
    }
  })
})

const activeTrace = ref<AiTurnTraceItem | null>(null)
const detailLoading = ref(false)

async function load() {
  loading.value = true
  error.value = ''
  try {
    traces.value = await adminApi.listAiTraces({
      intentMode: filterMode.value || undefined,
      status: filterStatus.value || undefined,
      keyword: keyword.value || undefined,
      limit: 60
    })
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '加载追踪记录失败'
  } finally {
    loading.value = false
  }
}

async function openDetail(item: AiTurnTraceItem) {
  detailLoading.value = true
  activeTrace.value = item
  try {
    activeTrace.value = await adminApi.getAiTraceDetail(item.id)
  } finally {
    detailLoading.value = false
  }
}

function statusClass(status: string) {
  if (status === 'ERROR') return 'bg-rose-600 text-white'
  if (status === 'FALLBACK' || status === 'WARN') return 'bg-amber-100 text-amber-800'
  return 'bg-emerald-100 text-emerald-700'
}

function spanIcon(type: string) {
  if (type === 'LLM_CALL') return Cpu
  if (type === 'GUARDRAIL') return ShieldAlert
  if (type === 'INTENT_CLASSIFY') return Activity
  return Wrench
}

function spanTypeClass(type: string) {
  if (type === 'LLM_CALL') return 'bg-violet-100 text-violet-700'
  if (type === 'GUARDRAIL') return 'bg-amber-100 text-amber-800'
  if (type === 'INTENT_CLASSIFY') return 'bg-sky-100 text-sky-700'
  return 'bg-emerald-100 text-emerald-700'
}

function formatTime(iso?: string | null) {
  if (!iso) return '-'
  return iso.replace('T', ' ').slice(0, 19)
}

onMounted(load)
</script>

<template>
  <div class="space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <h1 class="text-2xl font-semibold tracking-tight">AI 问答链路追踪</h1>
      <Button variant="outline" :disabled="loading" @click="load">
        <RefreshCw class="h-4 w-4" :class="{ 'animate-spin': loading }" />
        <span>刷新</span>
      </Button>
    </div>

    <Card class="p-4">
      <div class="flex flex-wrap items-center gap-3">
        <Select v-model="filterMode" :options="modeOptions" class="w-40" @change="load" />
        <Select v-model="filterStatus" :options="statusOptions" class="w-32" @change="load" />
        <Select v-model="sortBy" :options="traceSortOptions" class="w-40" />
        <Input v-model="keyword" placeholder="搜索用户输入 / AI 回复 / 模型名" class="w-64" @keyup.enter="load" />
        <Button @click="load">
          <Search class="h-4 w-4" />
          <span>查询</span>
        </Button>
      </div>
    </Card>

    <div v-if="error" class="rounded-lg border border-destructive/30 bg-destructive/10 px-4 py-2 text-sm text-destructive">
      {{ error }}
    </div>

    <a-spin :spinning="loading">
    <Card class="overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-sm">
          <thead class="border-b bg-muted/40 text-left text-xs text-muted-foreground">
            <tr>
              <th class="px-4 py-3">时间 / 会话</th>
              <th class="px-4 py-3">用户输入</th>
              <th class="px-4 py-3">意图模式 / 策略</th>
              <th class="px-4 py-3">模型 / 步骤数</th>
              <th class="px-4 py-3">耗时 / 状态</th>
            </tr>
          </thead>
          <tbody class="divide-y">
            <tr
              v-for="t in sortedTraces"
              :key="t.id"
              class="cursor-pointer hover:bg-muted/30"
              @click="openDetail(t)"
            >
              <td class="px-4 py-3 text-xs">
                <div class="font-mono text-muted-foreground">{{ formatTime(t.createdAt) }}</div>
                <div class="font-medium text-foreground mt-0.5">{{ t.conversationTitle }}</div>
              </td>
              <td class="px-4 py-3 max-w-xs">
                <div class="truncate font-medium">{{ t.userInput || '-' }}</div>
                <div class="truncate text-xs text-muted-foreground mt-0.5">{{ t.assistantReply || '-' }}</div>
              </td>
              <td class="px-4 py-3 text-xs">
                <Badge variant="outline">{{ t.intentMode ? dictLabel('INTENT_MODE', t.intentMode) : '-' }}</Badge>
                <div class="text-muted-foreground mt-0.5 font-mono">{{ t.strategyName || '-' }}</div>
              </td>
              <td class="px-4 py-3 text-xs">
                <div class="font-mono">{{ t.modelName || '-' }}</div>
                <div class="text-muted-foreground mt-0.5">{{ t.spanCount }} 个调用步骤</div>
              </td>
              <td class="px-4 py-3 text-xs">
                <span class="inline-flex rounded-full px-2 py-0.5 font-medium" :class="statusClass(t.status)">
                  {{ dictLabel('TRACE_STATUS', t.status) }}
                </span>
                <div class="mt-1 flex items-center gap-1 font-mono text-muted-foreground">
                  <Clock class="h-3 w-3" />
                  <span>{{ t.totalLatencyMs }} ms</span>
                </div>
              </td>
            </tr>
            <tr v-if="!loading && traces.length === 0">
              <td colspan="5" class="py-10 text-center text-muted-foreground">暂无 AI 问答追踪记录</td>
            </tr>
          </tbody>
        </table>
      </div>
    </Card>
    </a-spin>

    <!-- Trace Detail Drawer (Sticky Header + Mask Closable + Zero Top Gap) -->
    <a-drawer
      :open="Boolean(activeTrace)"
      width="760"
      placement="right"
      :mask-closable="true"
      destroy-on-close
      @close="activeTrace = null"
    >
      <template #title>
        <div v-if="activeTrace" class="min-w-0">
          <div class="text-base font-semibold text-slate-900">问答执行链路回溯</div>
          <div class="mt-0.5 truncate font-mono text-xs font-normal text-slate-500">
            Trace #{{ activeTrace.id }} · 会话 #{{ activeTrace.conversationId }} · {{ activeTrace.modelName }} · {{ activeTrace.totalLatencyMs }}ms
          </div>
        </div>
      </template>

      <div v-if="activeTrace" class="space-y-4">

        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <div class="rounded-lg border bg-muted/20 p-3 space-y-1">
            <div class="text-xs font-semibold text-muted-foreground">用户输入（定位：{{ activeTrace.currentCity || '未知' }}）</div>
            <div class="text-sm whitespace-pre-wrap">{{ activeTrace.userInput }}</div>
          </div>
          <div class="rounded-lg border bg-emerald-50/50 p-3 space-y-1">
            <div class="text-xs font-semibold text-emerald-800">AI 回复（卡片：{{ activeTrace.blocksSummary || 'TEXT' }}）</div>
            <div class="text-sm whitespace-pre-wrap">{{ activeTrace.assistantReply }}</div>
          </div>
        </div>

        <div v-if="activeTrace.errorMessage" class="rounded-lg border border-rose-300 bg-rose-50 px-3 py-2 text-xs text-rose-700">
          异常/降级原因：{{ activeTrace.errorMessage }}
        </div>

        <div v-if="activeTrace.parsedIntentJson" class="rounded-lg border p-3">
          <StructuredJsonView
            mode="object"
            title="本轮解析合并后的意图槽位"
            :data-json="activeTrace.parsedIntentJson"
          />
        </div>

        <div class="space-y-2">
          <div class="text-sm font-semibold">工具与模型调用时间轴（{{ activeTrace.spans?.length || 0 }} 步）</div>
          <div v-if="detailLoading" class="text-xs text-muted-foreground">加载调用明细...</div>
          <div
            v-for="s in activeTrace.spans"
            :key="s.id"
            class="rounded-lg border p-3 space-y-2 bg-background"
          >
            <div class="flex items-center justify-between gap-2">
              <div class="flex items-center gap-2">
                <span class="font-mono text-xs text-muted-foreground">#{{ s.seq }}</span>
                <span class="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-medium" :class="spanTypeClass(s.spanType)">
                  <component :is="spanIcon(s.spanType)" class="h-3 w-3" />
                  <span>{{ s.spanType }}</span>
                </span>
                <span class="font-mono text-xs font-semibold">{{ s.spanName }}</span>
              </div>
              <div class="flex items-center gap-2 text-xs">
                <span class="rounded px-1.5 py-0.5 text-[11px]" :class="statusClass(s.status)">{{ dictLabel('TRACE_STATUS', s.status) }}</span>
                <span class="font-mono text-muted-foreground">{{ s.latencyMs }} ms</span>
              </div>
            </div>
            <StructuredJsonView v-if="s.inputJson" mode="object" title="输入参数" :data-json="s.inputJson" compact />
            <StructuredJsonView v-if="s.outputJson" mode="object" title="返回结果" :data-json="s.outputJson" compact />
          </div>
        </div>
      </div>
    </a-drawer>
  </div>
</template>
