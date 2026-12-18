<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  ReloadOutlined,
  BankOutlined,
  EnvironmentOutlined,
  AuditOutlined,
  BugOutlined,
  FlagOutlined,
  ApiOutlined,
  PictureOutlined,
  ClockCircleOutlined
} from '@ant-design/icons-vue'
import { adminApi, api, automationApi, type SystemCapabilities } from '@/lib/api'

const router = useRouter()
const loading = ref(false)
const caps = ref<SystemCapabilities | null>(null)
const stats = ref({
  cities: 0,
  kb: 0,
  banners: 0,
  pendingFeedback: 0,
  pendingProposals: 0,
  openErrors: 0,
  enabledSkills: 0,
  totalSkills: 0,
  activeJobs: 0
})

async function load() {
  loading.value = true
  try {
    const [capRes, cities, banners, kb, fb, skills, proposals, jobs, errors] = await Promise.all([
      adminApi.capabilities(),
      adminApi.listCities().catch(() => []),
      adminApi.listBanners().catch(() => []),
      adminApi.listKbEntries().catch(() => []),
      adminApi.listFeedback('PENDING').catch(() => []),
      adminApi.listSkills().catch(() => []),
      automationApi.listProposals({ status: 'PENDING' }).catch(() => ({ stats: { totalPending: 0 } })),
      automationApi.listJobs().catch(() => []),
      api<{ items: unknown[] }>('/api/v1/admin/error-logs?status=OPEN&limit=100').catch(() => ({ items: [] }))
    ])
    caps.value = capRes
    stats.value = {
      cities: cities.length,
      kb: kb.length,
      banners: banners.filter((b) => b.enabled).length,
      pendingFeedback: fb.length,
      pendingProposals: proposals.stats?.totalPending ?? 0,
      openErrors: errors.items?.length ?? 0,
      enabledSkills: skills.filter((s) => s.enabled).length,
      totalSkills: skills.length,
      activeJobs: jobs.filter((j) => j.enabled).length
    }
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="space-y-4">
    <div class="flex items-center justify-between">
      <h2 class="m-0 text-lg font-semibold text-slate-900">工作台总览</h2>
      <a-button :loading="loading" @click="load">
        <template #icon><ReloadOutlined /></template>
        刷新数据
      </a-button>
    </div>

    <a-row :gutter="[16, 16]">
      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/cities')">
          <a-statistic title="覆盖城市" :value="stats.cities" suffix="座">
            <template #prefix><BankOutlined class="text-blue-600" /></template>
          </a-statistic>
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/pois')">
          <a-statistic title="景点与攻略资产" :value="stats.kb" suffix="条">
            <template #prefix><EnvironmentOutlined class="text-emerald-600" /></template>
          </a-statistic>
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/proposals')">
          <a-statistic
            title="待审变更提案"
            :value="stats.pendingProposals"
            :value-style="stats.pendingProposals > 0 ? { color: '#d97706' } : undefined"
          >
            <template #prefix><AuditOutlined class="text-amber-500" /></template>
          </a-statistic>
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/error-logs')">
          <a-statistic
            title="待排查异常"
            :value="stats.openErrors"
            :value-style="stats.openErrors > 0 ? { color: '#dc2626' } : undefined"
          >
            <template #prefix><BugOutlined class="text-rose-500" /></template>
          </a-statistic>
        </a-card>
      </a-col>

      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/scheduler')">
          <a-statistic title="运行中定时任务" :value="stats.activeJobs" suffix="项">
            <template #prefix><ClockCircleOutlined class="text-indigo-600" /></template>
          </a-statistic>
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/feedback')">
          <a-statistic title="待处理纠错" :value="stats.pendingFeedback">
            <template #prefix><FlagOutlined class="text-orange-500" /></template>
          </a-statistic>
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/skills')">
          <a-statistic title="已启用 AI 技能" :value="`${stats.enabledSkills} / ${stats.totalSkills}`">
            <template #prefix><ApiOutlined class="text-violet-600" /></template>
          </a-statistic>
        </a-card>
      </a-col>
      <a-col :xs="24" :sm="12" :lg="6">
        <a-card hoverable size="small" @click="router.push('/banners')">
          <a-statistic title="在线首页横幅" :value="stats.banners">
            <template #prefix><PictureOutlined class="text-cyan-600" /></template>
          </a-statistic>
        </a-card>
      </a-col>
    </a-row>

    <a-card v-if="caps" title="基础引擎状态" size="small">
      <a-space wrap>
        <a-tag :color="caps.llmEnabled ? 'success' : 'default'">
          大模型引擎 · {{ caps.llmEnabled ? '已接入' : '未配置' }}
        </a-tag>
        <a-tag :color="caps.amapEnabled ? 'success' : 'warning'">
          高德地图服务 · {{ caps.amapEnabled ? '已接入' : '未配置' }}
        </a-tag>
        <a-tag v-if="caps.storageMode" color="blue">
          对象存储 · {{ caps.storageMode }}
        </a-tag>
      </a-space>
    </a-card>
  </div>
</template>
