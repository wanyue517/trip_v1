<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import {
  CheckOutlined,
  CloseOutlined,
  RollbackOutlined,
  ReloadOutlined,
  DiffOutlined,
  LinkOutlined,
  EyeOutlined
} from '@ant-design/icons-vue'
import { adminApi, automationApi, type ChangeProposalItem, type CityProfileItem, type EntityChangeLogItem } from '@/lib/api'
import { loadSystemDicts } from '@/lib/dict'
import DictTag from '@/components/DictTag.vue'
import StructuredJsonView from '@/components/StructuredJsonView.vue'
import Tabs from '@/components/ui/Tabs.vue'

const activeSection = ref('PROPOSALS')
const batchScope = ref('ALL')
const priorityFilter = ref('ALL')
const moduleFilter = ref('ALL')
const actionFilter = ref('ALL')
const statusFilter = ref('PENDING')
const provinceFilter = ref('')
const cityFilter = ref('')
const keyword = ref('')
const sortBy = ref('PRIORITY')

const todayDate = ref('')
const proposals = ref<ChangeProposalItem[]>([])
const changeLogs = ref<EntityChangeLogItem[]>([])
const allCities = ref<CityProfileItem[]>([])
const stats = ref({ totalPending: 0, todayPending: 0, carryoverPending: 0, p0Urgent: 0, p1High: 0 })
const loading = ref(false)
const batchProcessing = ref(false)
const selectedRowKeys = ref<Array<string | number>>([])
const inspecting = ref<ChangeProposalItem | null>(null)
const inspectingLog = ref<EntityChangeLogItem | null>(null)

const cityToProvince = computed(() => {
  const m: Record<string, string> = {}
  for (const c of allCities.value) {
    m[c.cityName] = c.province
  }
  return m
})

function resolveProvince(cityName?: string | null): string {
  if (!cityName) return ''
  const clean = cityName.replace(/市$/, '').trim()
  return cityToProvince.value[cityName] || cityToProvince.value[clean] || ''
}

const provinceOptions = computed(() => {
  const set = new Set<string>()
  for (const c of allCities.value) {
    if (c.province) set.add(c.province)
  }
  for (const p of proposals.value) {
    const prov = resolveProvince(p.cityName)
    if (prov) set.add(prov)
  }
  const list = Array.from(set).sort((a, b) => a.localeCompare(b, 'zh-CN'))
  return [{ value: '', label: '全部省份' }, ...list.map((v) => ({ value: v, label: v }))]
})

const cityOptions = computed(() => {
  const set = new Set<string>()
  for (const c of allCities.value) {
    if (!c.cityName) continue
    if (provinceFilter.value && c.province !== provinceFilter.value) continue
    set.add(c.cityName)
  }
  for (const p of proposals.value) {
    if (!p.cityName) continue
    if (provinceFilter.value && resolveProvince(p.cityName) !== provinceFilter.value) continue
    set.add(p.cityName)
  }
  const list = Array.from(set).sort((a, b) => a.localeCompare(b, 'zh-CN'))
  return [{ value: '', label: '全部城市' }, ...list.map((v) => ({ value: v, label: v }))]
})

const priorityOptions = [
  { value: 'ALL', label: '全部优先级' },
  { value: 'P0_URGENT', label: 'P0 紧急' },
  { value: 'P1_HIGH', label: 'P1 高优' },
  { value: 'P2_NORMAL', label: 'P2 常规' }
]

const actionOptions = [
  { value: 'ALL', label: '新增 / 变更' },
  { value: 'CREATE', label: '仅新增' },
  { value: 'UPDATE', label: '仅变更' },
  { value: 'CLOSE_ALERT', label: '仅闭园预警' }
]

const moduleOptions = [
  { value: 'ALL', label: '全部模块' },
  { value: 'POI', label: '景点信息' },
  { value: 'ADVISORY', label: '闭园预警' },
  { value: 'BOOKING_RULE', label: '预约规则' }
]

const statusOptions = [
  { value: 'PENDING', label: '待审核' },
  { value: 'APPROVED', label: '已通过' },
  { value: 'REJECTED', label: '已驳回' }
]

const sortOptions = [
  { value: 'PRIORITY', label: '按优先级排序' },
  { value: 'TITLE_ASC', label: '按名称拼音 A→Z' },
  { value: 'CITY_ASC', label: '按城市拼音 A→Z' },
  { value: 'PROVINCE_ASC', label: '按省份拼音 A→Z' },
  { value: 'CONFIDENCE_DESC', label: '按置信度从高到低' },
  { value: 'DATE_DESC', label: '按发现日期最新' },
  { value: 'HIT_DESC', label: '按连续捕获次数' }
]

function priorityRank(p?: string | null) {
  if (p === 'P0_URGENT') return 0
  if (p === 'P1_HIGH') return 1
  return 2
}

const filteredAndSortedProposals = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  const list = proposals.value.filter((item) => {
    if (actionFilter.value !== 'ALL' && item.actionType !== actionFilter.value) return false
    if (provinceFilter.value && resolveProvince(item.cityName) !== provinceFilter.value) return false
    if (cityFilter.value && item.cityName !== cityFilter.value) return false
    if (kw) {
      const hay = `${item.title || ''} ${item.cityName || ''} ${resolveProvince(item.cityName)} ${item.diffSummary || ''}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })

  return [...list].sort((a, b) => {
    switch (sortBy.value) {
      case 'TITLE_ASC':
        return (a.title || '').localeCompare(b.title || '', 'zh-CN')
      case 'CITY_ASC':
        return (a.cityName || '').localeCompare(b.cityName || '', 'zh-CN')
      case 'PROVINCE_ASC':
        return resolveProvince(a.cityName).localeCompare(resolveProvince(b.cityName), 'zh-CN')
      case 'CONFIDENCE_DESC':
        return (b.confidence ?? 0) - (a.confidence ?? 0)
      case 'DATE_DESC':
        return (b.batchDate || '').localeCompare(a.batchDate || '')
      case 'HIT_DESC':
        return (b.hitCount ?? 0) - (a.hitCount ?? 0)
      default: {
        const pr = priorityRank(a.priority) - priorityRank(b.priority)
        if (pr !== 0) return pr
        return (b.batchDate || '').localeCompare(a.batchDate || '')
      }
    }
  })
})

const proposalColumns = [
  {
    title: '类型',
    key: 'actionType',
    width: 92,
    sorter: (a: ChangeProposalItem, b: ChangeProposalItem) => (a.actionType || '').localeCompare(b.actionType || '')
  },
  {
    title: '优先级 / 批次',
    key: 'priority',
    width: 170,
    sorter: (a: ChangeProposalItem, b: ChangeProposalItem) => priorityRank(a.priority) - priorityRank(b.priority)
  },
  {
    title: '省市',
    key: 'location',
    width: 130,
    sorter: (a: ChangeProposalItem, b: ChangeProposalItem) => (a.cityName || '').localeCompare(b.cityName || '', 'zh-CN')
  },
  {
    title: '景点 / 对象',
    key: 'title',
    width: 210,
    sorter: (a: ChangeProposalItem, b: ChangeProposalItem) => (a.title || '').localeCompare(b.title || '', 'zh-CN')
  },
  { title: '变更摘要', dataIndex: 'diffSummary', key: 'diffSummary', ellipsis: true },
  {
    title: '置信度',
    key: 'confidence',
    width: 92,
    sorter: (a: ChangeProposalItem, b: ChangeProposalItem) => (a.confidence ?? 0) - (b.confidence ?? 0)
  },
  { title: '操作', key: 'action', width: 210, fixed: 'right' as const }
]

const historyColumns = [
  {
    title: '变更类型',
    key: 'changeType',
    width: 115,
    sorter: (a: EntityChangeLogItem, b: EntityChangeLogItem) => (a.changeType || '').localeCompare(b.changeType || '')
  },
  {
    title: '城市与对象',
    key: 'entity',
    width: 220,
    sorter: (a: EntityChangeLogItem, b: EntityChangeLogItem) => (a.entityTitle || '').localeCompare(b.entityTitle || '', 'zh-CN')
  },
  { title: '变更摘要', dataIndex: 'diffSummary', key: 'diffSummary', ellipsis: true },
  {
    title: '操作时间',
    key: 'createdAt',
    width: 165,
    sorter: (a: EntityChangeLogItem, b: EntityChangeLogItem) => (a.createdAt || '').localeCompare(b.createdAt || '')
  },
  { title: '操作', key: 'action', width: 150, fixed: 'right' as const }
]

const rowSelection = computed(() => ({
  selectedRowKeys: selectedRowKeys.value,
  onChange: (keys: Array<string | number>) => {
    selectedRowKeys.value = keys
  },
  getCheckboxProps: (record: ChangeProposalItem) => ({
    disabled: record.status !== 'PENDING'
  })
}))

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
    selectedRowKeys.value = []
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
  message.success(`已通过入库：${item.title}`)
  await loadProposals()
}

async function reject(item: ChangeProposalItem) {
  await automationApi.rejectProposal(item.id, '管理员忽略')
  inspecting.value = null
  message.info(`已驳回：${item.title}`)
  await loadProposals()
}

async function batchApprove() {
  if (selectedRowKeys.value.length === 0) return
  batchProcessing.value = true
  try {
    const res = await automationApi.batchApproveProposals(selectedRowKeys.value)
    message.success(`批量入库完成：成功 ${res.succeeded} 条${res.failed > 0 ? `，跳过 ${res.failed} 条` : ''}`)
    await loadProposals()
  } finally {
    batchProcessing.value = false
  }
}

async function batchReject() {
  if (selectedRowKeys.value.length === 0) return
  batchProcessing.value = true
  try {
    const res = await automationApi.batchRejectProposals(selectedRowKeys.value, '管理员批量驳回')
    message.info(`批量驳回完成：已驳回 ${res.succeeded} 条`)
    await loadProposals()
  } finally {
    batchProcessing.value = false
  }
}

async function rollback(log: EntityChangeLogItem) {
  await automationApi.rollbackChangeLog(log.id)
  message.success('已回滚至变更前快照')
  await loadChangeLogs()
}

function parseEvidence(raw?: string | null): Array<{ sourceName?: string; sourceUrl?: string; snippet?: string }> {
  if (!raw) return []
  try {
    return JSON.parse(raw)
  } catch {
    return []
  }
}

watch(provinceFilter, () => {
  if (cityFilter.value && provinceFilter.value && resolveProvince(cityFilter.value) !== provinceFilter.value) {
    cityFilter.value = ''
  }
})
watch([batchScope, priorityFilter, moduleFilter, statusFilter], loadProposals)
watch(activeSection, (v) => (v === 'HISTORY' ? loadChangeLogs() : loadProposals()))

onMounted(async () => {
  loadSystemDicts()
  adminApi.listCities().then((list) => (allCities.value = list)).catch(() => {})
  await loadProposals()
})
</script>

<template>
  <div class="space-y-4">
    <a-card size="small" :body-style="{ padding: '4px 16px' }">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <Tabs
          v-model="activeSection"
          :items="[
            { value: 'PROPOSALS', label: '变更审核队列', count: stats.totalPending },
            { value: 'HISTORY', label: '景点生命周期档案' }
          ]"
        />

        <a-button :loading="loading" @click="activeSection === 'HISTORY' ? loadChangeLogs() : loadProposals()">
          <template #icon><ReloadOutlined /></template>
          刷新
        </a-button>
      </div>
    </a-card>

    <template v-if="activeSection === 'PROPOSALS'">
      <a-row :gutter="[16, 16]">
        <a-col :xs="12" :sm="6">
          <a-card size="small"><a-statistic title="待审总计" :value="stats.totalPending" /></a-card>
        </a-col>
        <a-col :xs="12" :sm="6">
          <a-card size="small"><a-statistic title="今日新增" :value="stats.todayPending" :value-style="{ color: '#1677ff' }" /></a-card>
        </a-col>
        <a-col :xs="12" :sm="6">
          <a-card size="small"><a-statistic title="昨日及更早遗留" :value="stats.carryoverPending" :value-style="{ color: '#d97706' }" /></a-card>
        </a-col>
        <a-col :xs="12" :sm="6">
          <a-card size="small"><a-statistic title="P0 紧急预警" :value="stats.p0Urgent" :value-style="{ color: '#dc2626' }" /></a-card>
        </a-col>
      </a-row>

      <!-- Unified Filter & Sort Bar -->
      <a-card size="small">
        <div class="flex flex-col gap-3">
          <div class="flex flex-wrap items-center justify-between gap-3">
            <a-segmented
              v-model:value="batchScope"
              :options="[
                { value: 'ALL', label: `全部 (${stats.totalPending})` },
                { value: 'TODAY', label: `今日新增 (${stats.todayPending})` },
                { value: 'CARRYOVER', label: `昨日遗留 (${stats.carryoverPending})` }
              ]"
            />

            <a-space wrap>
              <a-select v-model:value="actionFilter" :options="actionOptions" style="width: 125px" />
              <a-select v-model:value="priorityFilter" :options="priorityOptions" style="width: 125px" />
              <a-select v-model:value="moduleFilter" :options="moduleOptions" style="width: 115px" />
              <a-select v-model:value="statusFilter" :options="statusOptions" style="width: 105px" />
            </a-space>
          </div>

          <div class="flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-3">
            <a-space wrap>
              <a-select
                v-model:value="provinceFilter"
                :options="provinceOptions"
                show-search
                option-filter-prop="label"
                style="width: 135px"
              />
              <a-select
                v-model:value="cityFilter"
                :options="cityOptions"
                show-search
                option-filter-prop="label"
                style="width: 140px"
              />
              <a-input
                v-model:value="keyword"
                placeholder="搜索景点名 / 摘要"
                style="width: 210px"
                allow-clear
              />
            </a-space>

            <a-space wrap>
              <a-select v-model:value="sortBy" :options="sortOptions" style="width: 165px" />
            </a-space>
          </div>

          <!-- Batch Action Bar -->
          <div
            v-if="selectedRowKeys.length > 0"
            class="flex flex-wrap items-center justify-between gap-3 rounded-md border border-blue-200 bg-blue-50/70 px-3 py-2"
          >
            <span class="text-xs font-medium text-blue-700">
              已勾选 <strong>{{ selectedRowKeys.length }}</strong> 条待审提案
            </span>
            <a-space>
              <a-popconfirm :title="`确认批量通过并入库这 ${selectedRowKeys.length} 条提案？`" @confirm="batchApprove">
                <a-button type="primary" :loading="batchProcessing">
                  <template #icon><CheckOutlined /></template>
                  批量通过入库
                </a-button>
              </a-popconfirm>
              <a-popconfirm :title="`确认批量驳回这 ${selectedRowKeys.length} 条提案？`" @confirm="batchReject">
                <a-button danger :loading="batchProcessing">
                  <template #icon><CloseOutlined /></template>
                  批量驳回
                </a-button>
              </a-popconfirm>
              <a-button type="text" @click="selectedRowKeys = []">取消选择</a-button>
            </a-space>
          </div>
        </div>
      </a-card>

      <a-card size="small" :body-style="{ padding: '0' }">
        <a-table
          :columns="proposalColumns"
          :data-source="filteredAndSortedProposals"
          :loading="loading"
          :row-selection="rowSelection"
          :scroll="{ x: 1080 }"
          row-key="id"
          size="middle"
          :pagination="{ pageSize: 15, showSizeChanger: true, showQuickJumper: true, showTotal: (t: number) => `共 ${t} 条` }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'actionType'">
              <DictTag dict-type="ACTION_TYPE" :code="record.actionType" />
            </template>
            <template v-else-if="column.key === 'priority'">
              <a-space :size="4" wrap>
                <DictTag dict-type="PROPOSAL_PRIORITY" :code="record.priority" />
                <a-tag :color="record.batchDate === todayDate ? 'blue' : 'orange'" class="!m-0">
                  {{ record.batchDate === todayDate ? '今日' : `遗留 ${record.batchDate}` }}
                </a-tag>
              </a-space>
            </template>
            <template v-else-if="column.key === 'location'">
              <div class="font-medium text-slate-800">{{ record.cityName || '全国' }}</div>
              <div v-if="resolveProvince(record.cityName)" class="text-[11px] text-slate-400">
                {{ resolveProvince(record.cityName) }}
              </div>
            </template>
            <template v-else-if="column.key === 'title'">
              <a class="font-medium text-slate-900 hover:text-blue-600" @click="inspecting = record">
                {{ record.title }}
              </a>
              <div class="mt-0.5 flex items-center gap-1.5">
                <DictTag dict-type="MODULE_TYPE" :code="record.moduleType" />
                <span v-if="record.hitCount > 1" class="text-[11px] text-amber-600">×{{ record.hitCount }}</span>
              </div>
            </template>
            <template v-else-if="column.key === 'confidence'">
              <span class="font-mono text-xs font-medium">{{ record.confidence }}%</span>
            </template>
            <template v-else-if="column.key === 'action'">
              <a-space :size="0" split>
                <a-button type="link" size="small" @click="inspecting = record">
                  <template #icon><DiffOutlined /></template>
                  详情
                </a-button>
                <template v-if="record.status === 'PENDING'">
                  <a-button type="link" size="small" @click="approve(record)">
                    <template #icon><CheckOutlined /></template>
                    通过
                  </a-button>
                  <a-popconfirm title="确认驳回该提案？" @confirm="reject(record)">
                    <a-button type="link" size="small" danger>
                      <template #icon><CloseOutlined /></template>
                      驳回
                    </a-button>
                  </a-popconfirm>
                </template>
              </a-space>
            </template>
          </template>
        </a-table>
      </a-card>
    </template>

    <template v-else>
      <a-card size="small" :body-style="{ padding: '0' }">
        <a-table
          :columns="historyColumns"
          :data-source="changeLogs"
          :loading="loading"
          row-key="id"
          size="middle"
          :pagination="{ pageSize: 20, showSizeChanger: true, showTotal: (t: number) => `共 ${t} 条` }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'changeType'">
              <DictTag dict-type="CHANGE_TYPE" :code="record.changeType" />
            </template>
            <template v-else-if="column.key === 'entity'">
              <span class="font-medium">{{ record.cityName ? `${record.cityName} · ` : '' }}{{ record.entityTitle }}</span>
            </template>
            <template v-else-if="column.key === 'createdAt'">
              <span class="font-mono text-xs text-slate-500">
                {{ new Date(record.createdAt).toLocaleString('zh-CN', { hour12: false }) }}
              </span>
            </template>
            <template v-else-if="column.key === 'action'">
              <a-space :size="0" split>
                <a-button type="link" size="small" @click="inspectingLog = record">
                  <template #icon><EyeOutlined /></template>
                  详情
                </a-button>
                <a-popconfirm
                  v-if="record.beforeJson && record.changeType !== 'ROLLBACK'"
                  title="确认回滚至变更前快照？"
                  @confirm="rollback(record)"
                >
                  <a-button type="link" size="small" danger>
                    <template #icon><RollbackOutlined /></template>
                    回滚
                  </a-button>
                </a-popconfirm>
              </a-space>
            </template>
          </template>
        </a-table>
      </a-card>
    </template>

    <!-- Human-Readable Diff / New Asset Inspector Modal -->
    <a-modal
      :open="Boolean(inspecting)"
      width="780px"
      @cancel="inspecting = null"
    >
      <template #title>
        <a-space v-if="inspecting">
          <DictTag dict-type="ACTION_TYPE" :code="inspecting.actionType" />
          <span>{{ inspecting.cityName ? `${inspecting.cityName} · ` : '' }}{{ inspecting.title }}</span>
        </a-space>
      </template>

      <div v-if="inspecting" class="space-y-4">
        <a-alert
          :type="inspecting.actionType === 'CLOSE_ALERT' ? 'warning' : 'info'"
          :message="inspecting.diffSummary"
          show-icon
        />

        <StructuredJsonView
          :mode="inspecting.actionType === 'CREATE' ? 'object' : 'diff'"
          :title="inspecting.actionType === 'CREATE' ? '拟新增景点信息' : '字段变更对比'"
          :before-json="inspecting.beforeJson"
          :after-json="inspecting.afterJson"
        />

        <div v-if="parseEvidence(inspecting.evidenceJson).length > 0" class="space-y-2">
          <div class="text-xs font-semibold text-slate-600">采集依据</div>
          <a-card
            v-for="(ev, idx) in parseEvidence(inspecting.evidenceJson)"
            :key="idx"
            size="small"
            class="bg-slate-50"
          >
            <div class="flex items-center justify-between gap-2 text-xs">
              <span class="font-medium">{{ ev.sourceName || '外部数据源' }}</span>
              <a
                v-if="ev.sourceUrl"
                :href="ev.sourceUrl"
                target="_blank"
                rel="noopener noreferrer"
                class="inline-flex items-center gap-1 text-blue-600 hover:underline"
              >
                <LinkOutlined />
                查看定位 / 原链接
              </a>
            </div>
            <div v-if="ev.snippet" class="mt-1 text-xs text-slate-500">{{ ev.snippet }}</div>
          </a-card>
        </div>
      </div>

      <template #footer>
        <a-space>
          <a-button @click="inspecting = null">关闭</a-button>
          <template v-if="inspecting?.status === 'PENDING'">
            <a-button danger @click="reject(inspecting)">驳回</a-button>
            <a-button type="primary" @click="approve(inspecting)">确认通过并入库</a-button>
          </template>
        </a-space>
      </template>
    </a-modal>

    <!-- Lifecycle Change Log Detail Modal -->
    <a-modal
      :open="Boolean(inspectingLog)"
      :title="`历史变更快照 · ${inspectingLog?.entityTitle || ''}`"
      width="760px"
      :footer="null"
      @cancel="inspectingLog = null"
    >
      <div v-if="inspectingLog" class="space-y-3">
        <StructuredJsonView
          :mode="inspectingLog.beforeJson ? 'diff' : 'object'"
          :title="inspectingLog.beforeJson ? '变更前后对比' : '入库详情'"
          :before-json="inspectingLog.beforeJson"
          :after-json="inspectingLog.afterJson"
        />
      </div>
    </a-modal>
  </div>
</template>
