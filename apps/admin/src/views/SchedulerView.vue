<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  PlayCircleOutlined,
  ClockCircleOutlined,
  MailOutlined,
  HistoryOutlined,
  ReloadOutlined,
  SettingOutlined
} from '@ant-design/icons-vue'
import { automationApi, type JobExecutionLogItem, type ScheduledJobItem } from '@/lib/api'
import { loadSystemDicts } from '@/lib/dict'
import DictTag from '@/components/DictTag.vue'

const jobs = ref<ScheduledJobItem[]>([])
const logs = ref<JobExecutionLogItem[]>([])
const loading = ref(false)
const logsLoading = ref(false)
const runningId = ref<string | number | null>(null)
const editingJob = ref<ScheduledJobItem | null>(null)
const logsModalOpen = ref(false)
const activeLogJobCode = ref<string>('')
const saving = ref(false)

const cronPresets = [
  { value: '0 0 */6 * * *', label: '每 6 小时 (0 0 */6 * * *)' },
  { value: '0 15 3 * * *', label: '每天 03:15 (0 15 3 * * *)' },
  { value: '0 0 4 * * *', label: '每天 04:00 (0 0 4 * * *)' },
  { value: '0 0 8 * * *', label: '每天 08:00 (0 0 8 * * *)' },
  { value: '0 30 8 * * *', label: '每天 08:30 (0 30 8 * * *)' },
  { value: '0 0 8,18 * * *', label: '每天 08:00 / 18:00 (0 0 8,18 * * *)' },
  { value: '0 30 9 * * 1', label: '每周一 09:30 (0 30 9 * * 1)' }
]

const editForm = ref({
  cronExpr: '',
  intervalLabel: '',
  notifyEmailEnabled: true,
  notifyEmailTo: ''
})

const logColumns = [
  {
    title: '状态',
    key: 'status',
    width: 90,
    sorter: (a: JobExecutionLogItem, b: JobExecutionLogItem) => (a.status || '').localeCompare(b.status || '')
  },
  {
    title: '任务名称',
    key: 'jobName',
    width: 200,
    sorter: (a: JobExecutionLogItem, b: JobExecutionLogItem) => (a.jobCode || '').localeCompare(b.jobCode || '')
  },
  { title: '触发方式', key: 'triggerType', width: 100 },
  {
    title: '耗时',
    key: 'durationMs',
    width: 95,
    sorter: (a: JobExecutionLogItem, b: JobExecutionLogItem) => (a.durationMs ?? 0) - (b.durationMs ?? 0)
  },
  {
    title: '新增 / 合并',
    key: 'proposals',
    width: 115,
    sorter: (a: JobExecutionLogItem, b: JobExecutionLogItem) => (a.proposalsCreated ?? 0) - (b.proposalsCreated ?? 0)
  },
  { title: '执行摘要', key: 'summary', ellipsis: true },
  {
    title: '开始时间',
    key: 'startedAt',
    width: 165,
    sorter: (a: JobExecutionLogItem, b: JobExecutionLogItem) => (a.startedAt || '').localeCompare(b.startedAt || '')
  }
]

async function loadJobs() {
  loading.value = true
  try {
    jobs.value = await automationApi.listJobs()
  } finally {
    loading.value = false
  }
}

async function toggleEnabled(job: ScheduledJobItem, checked: boolean) {
  const updated = await automationApi.updateJob(job.id, { enabled: checked })
  const idx = jobs.value.findIndex((j) => j.id === job.id)
  if (idx >= 0) jobs.value[idx] = updated
  message.success(`${job.jobName} 已${checked ? '启用' : '暂停'}（实时生效）`)
}

async function runNow(job: ScheduledJobItem) {
  runningId.value = job.id
  try {
    const res = await automationApi.runJobNow(job.id)
    message.success(`${job.jobName} 执行完成：${res.summary || res.status}`)
    await loadJobs()
  } finally {
    runningId.value = null
  }
}

function openEdit(job: ScheduledJobItem) {
  editingJob.value = job
  editForm.value = {
    cronExpr: job.cronExpr,
    intervalLabel: job.intervalLabel || '',
    notifyEmailEnabled: job.notifyEmailEnabled,
    notifyEmailTo: job.notifyEmailTo || ''
  }
}

function onPresetChange(val: unknown) {
  const next = String(val || '')
  editForm.value.cronExpr = next
  const found = cronPresets.find((p) => p.value === next)
  if (found) editForm.value.intervalLabel = found.label.split(' (')[0]
}

async function saveEdit() {
  if (!editingJob.value) return
  saving.value = true
  try {
    const updated = await automationApi.updateJob(editingJob.value.id, {
      cronExpr: editForm.value.cronExpr,
      intervalLabel: editForm.value.intervalLabel,
      notifyEmailEnabled: editForm.value.notifyEmailEnabled,
      notifyEmailTo: editForm.value.notifyEmailTo
    })
    const idx = jobs.value.findIndex((j) => j.id === updated.id)
    if (idx >= 0) jobs.value[idx] = updated
    editingJob.value = null
    message.success('调度规则已保存并热生效')
  } finally {
    saving.value = false
  }
}

async function loadLogs(jobCode?: string) {
  logsLoading.value = true
  try {
    logs.value = await automationApi.listJobLogs(jobCode || undefined, 50)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载执行日志失败')
  } finally {
    logsLoading.value = false
  }
}

async function openLogs(job?: ScheduledJobItem) {
  activeLogJobCode.value = job?.jobCode || ''
  logsModalOpen.value = true
  await loadLogs(activeLogJobCode.value)
}

function formatTime(iso?: string | null) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString('zh-CN', { hour12: false })
}

onMounted(() => {
  loadSystemDicts()
  loadJobs()
})
</script>

<template>
  <div class="space-y-4">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <h2 class="m-0 text-lg font-semibold text-slate-900">定时任务调度中心</h2>
      <a-space>
        <a-button @click="openLogs()">
          <template #icon><HistoryOutlined /></template>
          执行日志
        </a-button>
        <a-button :loading="loading" @click="loadJobs">
          <template #icon><ReloadOutlined /></template>
          刷新
        </a-button>
      </a-space>
    </div>

    <a-spin :spinning="loading">
      <a-row :gutter="[16, 16]">
        <a-col v-for="job in jobs" :key="job.id" :xs="24" :lg="12">
          <a-card size="small" class="h-full">
            <template #title>
              <a-space :size="8">
                <span class="font-semibold">{{ job.jobName }}</span>
                <DictTag dict-type="JOB_GROUP" :code="job.jobGroup" />
              </a-space>
            </template>
            <template #extra>
              <a-switch
                :checked="job.enabled"
                checked-children="运行"
                un-checked-children="暂停"
                @update:checked="(v: boolean) => toggleEnabled(job, Boolean(v))"
              />
            </template>

            <div class="space-y-3">
              <p class="m-0 text-xs text-slate-500">{{ job.description }}</p>

              <a-space wrap :size="6">
                <a-tag color="default" class="!m-0 font-mono">
                  <ClockCircleOutlined class="mr-1" />
                  {{ job.intervalLabel || job.cronExpr }}
                </a-tag>
                <a-tag v-if="job.notifyEmailEnabled" color="blue" class="!m-0">
                  <MailOutlined class="mr-1" />
                  {{ job.notifyEmailTo || '邮件摘要已开启' }}
                </a-tag>
                <DictTag dict-type="JOB_STATUS" :code="job.lastStatus || 'IDLE'" />
              </a-space>

              <div class="rounded bg-slate-50 px-3 py-2 text-xs text-slate-600">
                <div>最近结果：{{ job.lastSummary || '尚未执行' }}</div>
                <div class="mt-0.5 text-slate-400">上次运行：{{ formatTime(job.lastRunAt) }}</div>
              </div>

              <div class="flex items-center justify-end gap-2 border-t border-slate-100 pt-2.5">
                <a-button size="small" type="text" @click="openLogs(job)">日志</a-button>
                <a-button size="small" @click="openEdit(job)">
                  <template #icon><SettingOutlined /></template>
                  调整频率
                </a-button>
                <a-button
                  size="small"
                  type="primary"
                  :loading="runningId === job.id"
                  @click="runNow(job)"
                >
                  <template #icon><PlayCircleOutlined /></template>
                  立即执行
                </a-button>
              </div>
            </div>
          </a-card>
        </a-col>
      </a-row>
    </a-spin>

    <!-- Edit Cron & Email Modal -->
    <a-modal
      :open="Boolean(editingJob)"
      :title="`调度配置 · ${editingJob?.jobName || ''}`"
      :confirm-loading="saving"
      ok-text="保存并热生效"
      @ok="saveEdit"
      @cancel="editingJob = null"
    >
      <a-form layout="vertical" class="mt-2">
        <a-form-item label="快捷执行频率">
          <a-select
            :value="editForm.cronExpr"
            :options="cronPresets"
            placeholder="选择预设频率"
            @update:value="onPresetChange"
          />
        </a-form-item>
        <a-row :gutter="12">
          <a-col :span="12">
            <a-form-item label="Cron 表达式">
              <a-input v-model:value="editForm.cronExpr" placeholder="0 0 8 * * *" />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="频率标签">
              <a-input v-model:value="editForm.intervalLabel" placeholder="每天 08:00" />
            </a-form-item>
          </a-col>
        </a-row>
        <a-form-item>
          <div class="flex items-center justify-between rounded border border-slate-200 px-3 py-2">
            <span class="text-sm font-medium">发现变更时发送邮件摘要</span>
            <a-switch v-model:checked="editForm.notifyEmailEnabled" />
          </div>
        </a-form-item>
        <a-form-item v-if="editForm.notifyEmailEnabled" label="收件人邮箱">
          <a-input v-model:value="editForm.notifyEmailTo" placeholder="admin@example.com" />
        </a-form-item>
      </a-form>
    </a-modal>

    <!-- Execution Logs Modal -->
    <a-modal
      v-model:open="logsModalOpen"
      :title="activeLogJobCode ? `执行日志 · ${jobs.find((j) => j.jobCode === activeLogJobCode)?.jobName || activeLogJobCode}` : '全部任务执行日志'"
      width="980px"
      :footer="null"
    >
      <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
        <a-select
          :value="activeLogJobCode"
          style="width: 260px"
          :options="[{ value: '', label: '全部定时任务' }, ...jobs.map((j) => ({ value: j.jobCode, label: j.jobName }))]"
          @update:value="(v: string) => { activeLogJobCode = v || ''; loadLogs(activeLogJobCode) }"
        />
        <a-button :loading="logsLoading" @click="loadLogs(activeLogJobCode)">
          <template #icon><ReloadOutlined /></template>
          刷新日志
        </a-button>
      </div>
      <a-table
        :columns="logColumns"
        :data-source="logs"
        :loading="logsLoading"
        row-key="id"
        size="small"
        :pagination="{ pageSize: 12, showTotal: (t: number) => `共 ${t} 条记录` }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <DictTag dict-type="JOB_STATUS" :code="record.status" />
          </template>
          <template v-else-if="column.key === 'jobName'">
            <span class="font-medium">{{ jobs.find((j) => j.jobCode === record.jobCode)?.jobName || record.jobCode }}</span>
          </template>
          <template v-else-if="column.key === 'triggerType'">
            <DictTag dict-type="TRIGGER_TYPE" :code="record.triggerType" />
          </template>
          <template v-else-if="column.key === 'durationMs'">
            <span class="font-mono text-xs">{{ record.durationMs }} ms</span>
          </template>
          <template v-else-if="column.key === 'proposals'">
            <span class="text-xs">{{ record.proposalsCreated }} / {{ record.proposalsMerged }}</span>
          </template>
          <template v-else-if="column.key === 'summary'">
            <span class="text-xs text-slate-600">{{ record.summary || record.errorMessage || '-' }}</span>
          </template>
          <template v-else-if="column.key === 'startedAt'">
            <span class="font-mono text-xs text-slate-500">{{ formatTime(record.startedAt) }}</span>
          </template>
        </template>
      </a-table>
    </a-modal>
  </div>
</template>
