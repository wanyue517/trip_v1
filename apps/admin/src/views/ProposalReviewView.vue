<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import {
  CheckOutlined,
  CloseOutlined,
  RollbackOutlined,
  ReloadOutlined,
  DiffOutlined,
  LinkOutlined
} from '@ant-design/icons-vue'
import { automationApi, type ChangeProposalItem, type EntityChangeLogItem } from '@/lib/api'
import { loadSystemDicts } from '@/lib/dict'
import DictTag from '@/components/DictTag.vue'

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

const priorityOptions = [
  { value: 'ALL', label: '全部优先级' },
  { value: 'P0_URGENT', label: 'P0 紧急（闭园/封路）' },
  { value: 'P1_HIGH', label: 'P1 高优（网红/预约）' },
  { value: 'P2_NORMAL', label: 'P2 常规更新' }
]

const moduleOptions = [
  { value: 'ALL', label: '全部模块' },
  { value: 'POI', label: '景点 POI' },
  { value: 'ADVISORY', label: '闭园/风控预警' },
  { value: 'BOOKING_RULE', label: '预约规则' }
]

const statusOptions = [
  { value: 'PENDING', label: '待审核' },
  { value: 'APPROVED', label: '已通过' },
  { value: 'REJECTED', label: '已驳回' }
]

const proposalColumns = [
  { title: '优先级 / 批次', key: 'priority', width: 175 },
  { title: '模块', key: 'moduleType', width: 105 },
  { title: '城市与标题', key: 'title', width: 240 },
  { title: '变更摘要', dataIndex: 'diffSummary', key: 'diffSummary', ellipsis: true },
  { title: '置信度', key: 'confidence', width: 90 },
  { title: '操作', key: 'action', width: 220, fixed: 'right' as const }
]

const historyColumns = [
  { title: '变更类型', key: 'changeType', width: 115 },
  { title: '对象', key: 'entity', width: 220 },
  { title: '变更摘要', dataIndex: 'diffSummary', key: 'diffSummary', ellipsis: true },
  { title: '操作时间', key: 'createdAt', width: 165 },
  { title: '操作', key: 'action', width: 115, fixed: 'right' as const }
]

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
  message.success('已审核通过并入库')
  await loadProposals()
}

async function reject(item: ChangeProposalItem) {
  await automationApi.rejectProposal(item.id, '管理员忽略')
  inspecting.value = null
  message.info('已驳回该提案')
  await loadProposals()
}

async function rollback(log: EntityChangeLogItem) {
  await automationApi.rollbackChangeLog(log.id)
  message.success('已回滚至变更前快照')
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
  <div class="space-y-4">
    <a-card size="small">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <a-radio-group v-model:value="activeSection" button-style="solid">
          <a-radio-button value="PROPOSALS">变更审核队列 ({{ stats.totalPending }})</a-radio-button>
          <a-radio-button value="HISTORY">景点生命周期档案</a-radio-button>
        </a-radio-group>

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

      <a-card size="small">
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
            <a-select v-model:value="priorityFilter" :options="priorityOptions" style="width: 185px" />
            <a-select v-model:value="moduleFilter" :options="moduleOptions" style="width: 145px" />
            <a-select v-model:value="statusFilter" :options="statusOptions" style="width: 110px" />
          </a-space>
        </div>
      </a-card>

      <a-card size="small" :body-style="{ padding: '0' }">
        <a-table
          :columns="proposalColumns"
          :data-source="proposals"
          :loading="loading"
          row-key="id"
          size="middle"
          :pagination="{ pageSize: 15, showSizeChanger: true, showTotal: (t: number) => `共 ${t} 条` }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'priority'">
              <a-space :size="4" wrap>
                <DictTag dict-type="PROPOSAL_PRIORITY" :code="record.priority" />
                <a-tag :color="record.batchDate === todayDate ? 'blue' : 'orange'" class="!m-0">
                  {{ record.batchDate === todayDate ? '今日' : `遗留 ${record.batchDate}` }}
                </a-tag>
              </a-space>
            </template>
            <template v-else-if="column.key === 'moduleType'">
              <DictTag dict-type="MODULE_TYPE" :code="record.moduleType" />
            </template>
            <template v-else-if="column.key === 'title'">
              <div class="font-medium text-slate-900">
                <span v-if="record.cityName" class="text-blue-600">{{ record.cityName }} · </span>{{ record.title }}
              </div>
              <span v-if="record.hitCount > 1" class="text-[11px] text-amber-600">连续捕获 ×{{ record.hitCount }}</span>
            </template>
            <template v-else-if="column.key === 'confidence'">
              <span class="font-mono text-xs">{{ record.confidence }}%</span>
            </template>
            <template v-else-if="column.key === 'action'">
              <a-space :size="4">
                <a-button size="small" @click="inspecting = record">
                  <template #icon><DiffOutlined /></template>
                  Diff
                </a-button>
                <template v-if="record.status === 'PENDING'">
                  <a-button size="small" type="primary" @click="approve(record)">
                    <template #icon><CheckOutlined /></template>
                    通过
                  </a-button>
                  <a-popconfirm title="确认驳回该提案？" @confirm="reject(record)">
                    <a-button size="small" danger>
                      <template #icon><CloseOutlined /></template>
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
          :pagination="{ pageSize: 20 }"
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
              <a-popconfirm
                v-if="record.beforeJson && record.changeType !== 'ROLLBACK'"
                title="确认回滚至变更前快照？"
                @confirm="rollback(record)"
              >
                <a-button size="small" type="link">
                  <template #icon><RollbackOutlined /></template>
                  回滚
                </a-button>
              </a-popconfirm>
              <span v-else class="text-xs text-slate-400">—</span>
            </template>
          </template>
        </a-table>
      </a-card>
    </template>

    <!-- Diff Inspector Modal -->
    <a-modal
      :open="Boolean(inspecting)"
      :title="`差异对比 · ${inspecting?.title || ''}`"
      width="820px"
      @cancel="inspecting = null"
    >
      <div v-if="inspecting" class="space-y-4">
        <a-row :gutter="12">
          <a-col :span="12">
            <a-card size="small" title="变更前（当前库内值）" class="bg-slate-50">
              <pre class="m-0 max-h-72 overflow-auto whitespace-pre-wrap break-all font-mono text-xs">{{ JSON.stringify(parseJsonObj(inspecting.beforeJson), null, 2) }}</pre>
            </a-card>
          </a-col>
          <a-col :span="12">
            <a-card size="small" title="变更后（建议入库值）" class="border-emerald-200 bg-emerald-50/40">
              <pre class="m-0 max-h-72 overflow-auto whitespace-pre-wrap break-all font-mono text-xs">{{ JSON.stringify(parseJsonObj(inspecting.afterJson), null, 2) }}</pre>
            </a-card>
          </a-col>
        </a-row>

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
                查看原链接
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
  </div>
</template>
