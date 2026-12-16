<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { Check, X, RotateCcw, ExternalLink, RefreshCw, History } from 'lucide-vue-next'
import { automationApi, type ChangeProposalItem, type EntityChangeLogItem } from '@/lib/api'
import { dictLabel, dictVariant, loadSystemDicts } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Tabs from '@/components/ui/Tabs.vue'
import Select, { type SelectOption } from '@/components/ui/Select.vue'
import Dialog from '@/components/ui/Dialog.vue'

const activeSection = ref('PROPOSALS')
const batchScope = ref('ALL')
const priorityFilter = ref('ALL')
const moduleFilter = ref('ALL')
const statusFilter = ref('PENDING')

const todayDate = ref('')
const proposals = ref<ChangeProposalItem[]>([])
const changeLogs = ref<EntityChangeLogItem[]>([])
const stats = ref({ totalPending: 0, todayPending: 0, carryoverPending: 0, p0Urgent: 0, p1High: 0 })
const loading = ref(false)
const inspecting = ref<ChangeProposalItem | null>(null)

const priorityOptions: SelectOption[] = [
  { value: 'ALL', label: '全部优先级' },
  { value: 'P0_URGENT', label: 'P0 紧急（闭园/封路）' },
  { value: 'P1_HIGH', label: 'P1 高优（网红/预约）' },
  { value: 'P2_NORMAL', label: 'P2 常规更新' }
]

const moduleOptions: SelectOption[] = [
  { value: 'ALL', label: '全部模块' },
  { value: 'POI', label: '景点 POI' },
  { value: 'ADVISORY', label: '闭园/风控预警' },
  { value: 'BOOKING_RULE', label: '预约规则' }
]

const statusOptions: SelectOption[] = [
  { value: 'PENDING', label: '待审核' },
  { value: 'APPROVED', label: '已通过' },
  { value: 'REJECTED', label: '已驳回' }
]

const batchTabs = computed(() => [
  { value: 'ALL', label: '全部待办', count: stats.value.totalPending },
  { value: 'TODAY', label: '今日新增', count: stats.value.todayPending },
  { value: 'CARRYOVER', label: '昨日遗留', count: stats.value.carryoverPending }
])

async function loadProposals() {
  loading.value = true
  try {
    const res = await automationApi.listProposals({
      status: statusFilter.value,
      priority: priorityFilter.value,
      batchScope: batchScope.value,
      moduleType: moduleFilter.value
    })
    proposals.value = res.items
    todayDate.value = res.todayDate
    stats.value = res.stats
  } finally {
    loading.value = false
  }
}

async function loadChangeLogs() {
  loading.value = true
  try {
    changeLogs.value = await automationApi.listChangeLogs({ limit: 80 })
  } finally {
    loading.value = false
  }
}

async function approve(item: ChangeProposalItem) {
  await automationApi.approveProposal(item.id)
  inspecting.value = null
  await loadProposals()
}

async function reject(item: ChangeProposalItem) {
  await automationApi.rejectProposal(item.id, '管理员忽略')
  inspecting.value = null
  await loadProposals()
}

async function rollback(log: EntityChangeLogItem) {
  await automationApi.rollbackChangeLog(log.id)
  await loadChangeLogs()
}

function parseJsonObj(raw?: string | null): Record<string, unknown> {
  if (!raw) return {}
  try {
    return JSON.parse(raw)
  } catch {
    return { raw }
  }
}

function parseEvidence(raw?: string | null): Array<{ sourceName?: string; sourceUrl?: string; snippet?: string }> {
  if (!raw) return []
  try {
    return JSON.parse(raw)
  } catch {
    return []
  }
}

watch([batchScope, priorityFilter, moduleFilter, statusFilter], loadProposals)
watch(activeSection, (v) => (v === 'HISTORY' ? loadChangeLogs() : loadProposals()))
onMounted(() => {
  loadSystemDicts()
  loadProposals()
})
</script>

<template>
  <div class="space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <Tabs
        v-model="activeSection"
        :items="[
          { value: 'PROPOSALS', label: '变更审核队列', count: stats.totalPending },
          { value: 'HISTORY', label: '景点生命周期档案' }
        ]"
      />
      <Button variant="outline" size="sm" :disabled="loading" @click="activeSection === 'HISTORY' ? loadChangeLogs() : loadProposals()">
        <RefreshCw class="mr-1.5 h-3.5 w-3.5" :class="loading && 'animate-spin'" />
        刷新
      </Button>
    </div>

    <!-- Section 1: Incremental Diff Proposals -->
    <template v-if="activeSection === 'PROPOSALS'">
      <div class="grid gap-3 sm:grid-cols-4">
        <Card class="p-4">
          <div class="text-xs text-muted-foreground">待审总计</div>
          <div class="mt-1 text-2xl font-bold">{{ stats.totalPending }}</div>
        </Card>
        <Card class="p-4">
          <div class="text-xs text-muted-foreground">今日新增</div>
          <div class="mt-1 text-2xl font-bold text-primary">{{ stats.todayPending }}</div>
        </Card>
        <Card class="p-4">
          <div class="text-xs text-muted-foreground">昨日及更早遗留</div>
          <div class="mt-1 text-2xl font-bold text-amber-600">{{ stats.carryoverPending }}</div>
        </Card>
        <Card class="p-4">
          <div class="text-xs text-muted-foreground">P0 紧急预警</div>
          <div class="mt-1 text-2xl font-bold text-destructive">{{ stats.p0Urgent }}</div>
        </Card>
      </div>

      <div class="flex flex-wrap items-center justify-between gap-3">
        <Tabs v-model="batchScope" :items="batchTabs" />
        <div class="flex flex-wrap items-center gap-2">
          <Select v-model="priorityFilter" :options="priorityOptions" />
          <Select v-model="moduleFilter" :options="moduleOptions" />
          <Select v-model="statusFilter" :options="statusOptions" />
        </div>
      </div>

      <Card v-if="proposals.length === 0" class="p-10 text-center text-sm text-muted-foreground">
        当前筛选条件下无变更提案
      </Card>

      <div v-else class="space-y-3">
        <Card v-for="item in proposals" :key="item.id" class="p-4">
          <div class="flex flex-wrap items-start justify-between gap-4">
            <div class="min-w-0 flex-1 space-y-1.5">
              <div class="flex flex-wrap items-center gap-2">
                <Badge :variant="dictVariant('PROPOSAL_PRIORITY', item.priority)">
                  {{ dictLabel('PROPOSAL_PRIORITY', item.priority) }}
                </Badge>
                <Badge :variant="item.batchDate === todayDate ? 'outline' : 'secondary'">
                  {{ item.batchDate === todayDate ? '今日新增' : `遗留 · ${item.batchDate}` }}
                </Badge>
                <Badge :variant="dictVariant('MODULE_TYPE', item.moduleType)">{{ dictLabel('MODULE_TYPE', item.moduleType) }}</Badge>
                <span v-if="item.hitCount > 1" class="rounded bg-amber-50 px-1.5 py-0.5 text-[11px] font-medium text-amber-700">
                  连续捕获 ×{{ item.hitCount }}
                </span>
                <span class="text-xs text-muted-foreground">置信度 {{ item.confidence }}%</span>
              </div>
              <div class="text-sm font-semibold">
                <span v-if="item.cityName" class="text-primary">{{ item.cityName }} · </span>{{ item.title }}
              </div>
              <div class="text-xs text-muted-foreground">{{ item.diffSummary }}</div>
            </div>

            <div class="flex shrink-0 items-center gap-2">
              <Button variant="outline" size="sm" @click="inspecting = item">查看 Diff</Button>
              <template v-if="item.status === 'PENDING'">
                <Button variant="outline" size="sm" @click="reject(item)">
                  <X class="mr-1 h-3.5 w-3.5" />
                  驳回
                </Button>
                <Button size="sm" @click="approve(item)">
                  <Check class="mr-1 h-3.5 w-3.5" />
                  通过入库
                </Button>
              </template>
            </div>
          </div>
        </Card>
      </div>
    </template>

    <!-- Section 2: Entity Lifecycle Change History -->
    <template v-else>
      <Card v-if="changeLogs.length === 0" class="p-10 text-center text-sm text-muted-foreground">
        暂无审核入库的变更历史记录
      </Card>
      <div v-else class="space-y-3">
        <Card v-for="log in changeLogs" :key="log.id" class="p-4">
          <div class="flex flex-wrap items-center justify-between gap-3">
            <div class="space-y-1">
              <div class="flex items-center gap-2">
                <History class="h-3.5 w-3.5 text-muted-foreground" />
                <Badge :variant="dictVariant('CHANGE_TYPE', log.changeType)">{{ dictLabel('CHANGE_TYPE', log.changeType) }}</Badge>
                <span class="text-sm font-semibold">{{ log.cityName ? `${log.cityName} · ` : '' }}{{ log.entityTitle }}</span>
                <span class="text-xs text-muted-foreground">{{ new Date(log.createdAt).toLocaleString('zh-CN', { hour12: false }) }}</span>
              </div>
              <div class="text-xs text-muted-foreground">{{ log.diffSummary }}</div>
            </div>
            <Button v-if="log.beforeJson && log.changeType !== 'ROLLBACK'" variant="outline" size="sm" @click="rollback(log)">
              <RotateCcw class="mr-1 h-3.5 w-3.5" />
              回滚此变更
            </Button>
          </div>
        </Card>
      </div>
    </template>

    <!-- Diff Inspector Dialog -->
    <Dialog :open="Boolean(inspecting)" :title="`差异对比 · ${inspecting?.title || ''}`" max-width-class="max-w-3xl" @update:open="(v) => !v && (inspecting = null)">
      <div v-if="inspecting" class="space-y-4">
        <div class="grid gap-3 md:grid-cols-2">
          <div class="rounded-lg border bg-muted/30 p-3">
            <div class="mb-2 text-xs font-semibold text-muted-foreground">变更前（当前库内值）</div>
            <pre class="whitespace-pre-wrap break-all font-mono text-xs">{{ JSON.stringify(parseJsonObj(inspecting.beforeJson), null, 2) }}</pre>
          </div>
          <div class="rounded-lg border border-emerald-200 bg-emerald-50/40 p-3">
            <div class="mb-2 text-xs font-semibold text-emerald-700">变更后（建议入库值）</div>
            <pre class="whitespace-pre-wrap break-all font-mono text-xs">{{ JSON.stringify(parseJsonObj(inspecting.afterJson), null, 2) }}</pre>
          </div>
        </div>

        <div class="space-y-2">
          <div class="text-xs font-semibold text-muted-foreground">权威来源与证据（×{{ inspecting.hitCount }}）</div>
          <div v-for="(ev, i) in parseEvidence(inspecting.evidenceJson)" :key="i" class="rounded-md border p-2.5 text-xs">
            <div class="flex items-center justify-between">
              <span class="font-medium">{{ ev.sourceName || '采集源' }}</span>
              <a v-if="ev.sourceUrl" :href="ev.sourceUrl" target="_blank" class="inline-flex items-center gap-1 text-primary hover:underline">
                来源链接
                <ExternalLink class="h-3 w-3" />
              </a>
            </div>
            <div class="mt-1 text-muted-foreground">{{ ev.snippet }}</div>
          </div>
        </div>
      </div>
      <template #footer>
        <Button variant="outline" size="sm" @click="inspecting = null">关闭</Button>
        <template v-if="inspecting?.status === 'PENDING'">
          <Button variant="outline" size="sm" @click="reject(inspecting)">驳回</Button>
          <Button size="sm" @click="approve(inspecting)">确认通过并记录历史</Button>
        </template>
      </template>
    </Dialog>
  </div>
</template>
