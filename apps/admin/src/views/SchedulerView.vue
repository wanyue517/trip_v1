<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Play, Clock, Mail, History, RefreshCw } from 'lucide-vue-next'
import { automationApi, type JobExecutionLogItem, type ScheduledJobItem } from '@/lib/api'
import { dictLabel, dictVariant, loadSystemDicts } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Switch from '@/components/ui/Switch.vue'
import Select, { type SelectOption } from '@/components/ui/Select.vue'
import Input from '@/components/ui/Input.vue'
import Dialog from '@/components/ui/Dialog.vue'

const jobs = ref<ScheduledJobItem[]>([])
const logs = ref<JobExecutionLogItem[]>([])
const loading = ref(false)
const runningId = ref<string | number | null>(null)
const editingJob = ref<ScheduledJobItem | null>(null)
const logsDialogOpen = ref(false)
const activeLogJobCode = ref<string>('')
const feedbackMsg = ref('')

const cronPresets: SelectOption[] = [
  { value: '0 0 */6 * * *', label: '每 6 小时', description: '0 0 */6 * * *' },
  { value: '0 0 4 * * *', label: '每天 04:00', description: '0 0 4 * * *' },
  { value: '0 0 8 * * *', label: '每天 08:00', description: '0 0 8 * * *' },
  { value: '0 30 8 * * *', label: '每天 08:30', description: '0 30 8 * * *' },
  { value: '0 0 8,18 * * *', label: '每天 08:00 / 18:00', description: '0 0 8,18 * * *' },
  { value: '0 30 9 * * 1', label: '每周一 09:30', description: '0 30 9 * * 1' }
]

const editForm = ref({
  cronExpr: '',
  intervalLabel: '',
  notifyEmailEnabled: true,
  notifyEmailTo: ''
})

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
  feedbackMsg.value = `${job.jobName} 已${checked ? '启用' : '暂停'}（实时生效）`
}

async function runNow(job: ScheduledJobItem) {
  runningId.value = job.id
  try {
    const res = await automationApi.runJobNow(job.id)
    feedbackMsg.value = `${job.jobName} 执行完成：${res.summary || res.status}`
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

function onPresetChange(val: string) {
  editForm.value.cronExpr = val
  const found = cronPresets.find((p) => p.value === val)
  if (found) editForm.value.intervalLabel = found.label
}

async function saveEdit() {
  if (!editingJob.value) return
  const updated = await automationApi.updateJob(editingJob.value.id, {
    cronExpr: editForm.value.cronExpr,
    intervalLabel: editForm.value.intervalLabel,
    notifyEmailEnabled: editForm.value.notifyEmailEnabled,
    notifyEmailTo: editForm.value.notifyEmailTo
  })
  const idx = jobs.value.findIndex((j) => j.id === updated.id)
  if (idx >= 0) jobs.value[idx] = updated
  editingJob.value = null
  feedbackMsg.value = `调度规则已保存并热生效`
}

async function openLogs(job?: ScheduledJobItem) {
  activeLogJobCode.value = job?.jobCode || ''
  logs.value = await automationApi.listJobLogs(activeLogJobCode.value || undefined, 40)
  logsDialogOpen.value = true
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
  <div class="space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="text-lg font-semibold tracking-tight">定时任务调度中心</h2>
      </div>
      <div class="flex items-center gap-2">
        <Button variant="outline" size="sm" @click="openLogs()">
          <History class="mr-1.5 h-3.5 w-3.5" />
          执行日志
        </Button>
        <Button variant="outline" size="sm" :disabled="loading" @click="loadJobs">
          <RefreshCw class="mr-1.5 h-3.5 w-3.5" :class="loading && 'animate-spin'" />
          刷新
        </Button>
      </div>
    </div>

    <div v-if="feedbackMsg" class="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2 text-sm text-emerald-800">
      {{ feedbackMsg }}
    </div>

    <div class="grid gap-4 md:grid-cols-2">
      <Card v-for="job in jobs" :key="job.id" class="flex flex-col justify-between p-5">
        <div class="space-y-3">
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <div class="flex items-center gap-2">
                <h3 class="truncate text-sm font-semibold">{{ job.jobName }}</h3>
                <Badge :variant="dictVariant('JOB_GROUP', job.jobGroup)">{{ dictLabel('JOB_GROUP', job.jobGroup) }}</Badge>
              </div>
              <p class="mt-1 text-xs text-muted-foreground">{{ job.description }}</p>
            </div>
            <Switch :checked="job.enabled" @update:checked="(v) => toggleEnabled(job, v)" />
          </div>

          <div class="flex flex-wrap items-center gap-3 text-xs text-muted-foreground">
            <span class="inline-flex items-center gap-1 rounded bg-muted px-2 py-0.5 font-mono">
              <Clock class="h-3 w-3" />
              {{ job.intervalLabel || job.cronExpr }}
            </span>
            <span v-if="job.notifyEmailEnabled" class="inline-flex items-center gap-1 rounded bg-blue-50 px-2 py-0.5 text-blue-700">
              <Mail class="h-3 w-3" />
              {{ job.notifyEmailTo || '邮件摘要已开启' }}
            </span>
            <Badge :variant="dictVariant('JOB_STATUS', job.lastStatus || 'IDLE')">
              {{ dictLabel('JOB_STATUS', job.lastStatus || 'IDLE') }}
            </Badge>
          </div>

          <div class="rounded-md bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
            <div>最近结果：{{ job.lastSummary || '尚未执行' }}</div>
            <div class="mt-0.5">上次运行：{{ formatTime(job.lastRunAt) }}</div>
          </div>
        </div>

        <div class="mt-4 flex items-center justify-end gap-2 border-t pt-3">
          <Button variant="ghost" size="sm" @click="openLogs(job)">日志</Button>
          <Button variant="outline" size="sm" @click="openEdit(job)">调整频率</Button>
          <Button size="sm" :disabled="runningId === job.id" @click="runNow(job)">
            <Play class="mr-1 h-3.5 w-3.5" />
            {{ runningId === job.id ? '执行中…' : '立即执行' }}
          </Button>
        </div>
      </Card>
    </div>

    <!-- Edit Cron & Email Dialog -->
    <Dialog :open="Boolean(editingJob)" :title="`调度配置 · ${editingJob?.jobName || ''}`" @update:open="(v) => !v && (editingJob = null)">
      <div class="space-y-4">
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">快捷执行频率</label>
          <Select :model-value="editForm.cronExpr" :options="cronPresets" placeholder="选择预设频率" class="w-full" @update:model-value="onPresetChange" />
        </div>
        <div class="grid gap-3 sm:grid-cols-2">
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">Cron 表达式</label>
            <Input v-model="editForm.cronExpr" placeholder="0 0 8 * * *" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">频率标签</label>
            <Input v-model="editForm.intervalLabel" placeholder="每天 08:00" />
          </div>
        </div>
        <div class="flex items-center justify-between rounded-lg border px-3.5 py-2.5">
          <span class="text-sm font-medium">发现变更时发送邮件摘要</span>
          <Switch :checked="editForm.notifyEmailEnabled" @update:checked="(v) => (editForm.notifyEmailEnabled = v)" />
        </div>
        <div v-if="editForm.notifyEmailEnabled" class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">收件人邮箱</label>
          <Input v-model="editForm.notifyEmailTo" placeholder="admin@example.com" />
        </div>
      </div>
      <template #footer>
        <Button variant="outline" size="sm" @click="editingJob = null">取消</Button>
        <Button size="sm" @click="saveEdit">保存并热生效</Button>
      </template>
    </Dialog>

    <!-- Execution Logs Dialog -->
    <Dialog :open="logsDialogOpen" :title="activeLogJobCode ? `执行日志 · ${activeLogJobCode}` : '全部任务执行日志'" max-width-class="max-w-4xl" @update:open="(v) => (logsDialogOpen = v)">
      <div v-if="logs.length === 0" class="py-10 text-center text-sm text-muted-foreground">暂无执行记录</div>
      <div v-else class="divide-y">
        <div v-for="log in logs" :key="log.id" class="flex flex-wrap items-center justify-between gap-2 py-2.5 text-xs">
          <div class="min-w-0 space-y-0.5">
            <div class="flex items-center gap-2">
              <Badge :variant="dictVariant('JOB_STATUS', log.status)">{{ dictLabel('JOB_STATUS', log.status) }}</Badge>
              <span class="font-medium">{{ jobs.find((j) => j.jobCode === log.jobCode)?.jobName || log.jobCode }}</span>
              <Badge :variant="dictVariant('TRIGGER_TYPE', log.triggerType)">{{ dictLabel('TRIGGER_TYPE', log.triggerType) }}</Badge>
              <span class="text-muted-foreground">{{ log.durationMs }} ms</span>
            </div>
            <div class="text-muted-foreground">{{ log.summary || log.errorMessage }}</div>
          </div>
          <div class="text-right text-muted-foreground">
            <div>新增 {{ log.proposalsCreated }} / 合并 {{ log.proposalsMerged }}</div>
            <div>{{ formatTime(log.startedAt) }}</div>
          </div>
        </div>
      </div>
    </Dialog>
  </div>
</template>
