<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { ReloadOutlined, EyeOutlined, StopOutlined, CheckCircleOutlined } from '@ant-design/icons-vue'
import { adminApi, api, type CityProfileItem } from '@/lib/api'
import DictTag from '@/components/DictTag.vue'
import Tabs from '@/components/ui/Tabs.vue'

interface SocialPostItem {
  id: string
  authorName: string
  cityName?: string | null
  poiTitle?: string | null
  title?: string | null
  content: string
  mediaType: string
  visibility: string
  likeCount: number
  commentCount: number
  bookmarkCount: number
  reportCount: number
  status: string
  media: Array<{ id: string; mediaType: string; mediaUrl: string; coverUrl?: string | null }>
  createdAt?: string | null
}

interface SocialReportItem {
  id: string
  targetType: string
  targetId: string
  reporterId: string
  reasonCode: string
  reasonDetail?: string | null
  status: string
  reviewNote?: string | null
  createdAt?: string | null
}

const activeTab = ref('REPORTS')
const loading = ref(false)
const posts = ref<SocialPostItem[]>([])
const reports = ref<SocialReportItem[]>([])
const filterProvince = ref('')
const filterCity = ref('')
const keyword = ref('')
const allCities = ref<CityProfileItem[]>([])
const provinceOptions = computed(() => {
  const set = new Set<string>()
  for (const c of allCities.value) if (c.province) set.add(c.province)
  return [
    { value: '', label: '全部省份' },
    ...Array.from(set)
      .sort((a, b) => a.localeCompare(b, 'zh-CN'))
      .map((p) => ({ value: p, label: p }))
  ]
})
const cityToProvince = computed(() => {
  const m: Record<string, string> = {}
  for (const c of allCities.value) m[c.cityName] = c.province || ''
  return m
})
const cityOptions = computed(() => [
  { value: '', label: '全部城市' },
  ...allCities.value
    .filter((c) => !filterProvince.value || c.province === filterProvince.value)
    .map((c) => c.cityName)
    .filter(Boolean)
    .sort((a, b) => a.localeCompare(b, 'zh-CN'))
    .map((name) => ({ value: name, label: name }))
])
const displayedPosts = computed(() => {
  if (!filterProvince.value) return posts.value
  return posts.value.filter((p) => {
    const clean = (p.cityName || '').replace(/市$/, '').trim()
    return (cityToProvince.value[p.cityName || ''] || cityToProvince.value[clean] || '') === filterProvince.value
  })
})
function onProvinceChange() {
  if (filterCity.value && filterProvince.value && cityToProvince.value[filterCity.value] !== filterProvince.value) {
    filterCity.value = ''
  }
  load()
}
const selectedPost = ref<SocialPostItem | null>(null)

const reportColumns = [
  { title: '对象类型', key: 'targetType', width: 95 },
  { title: '对象 ID', dataIndex: 'targetId', key: 'targetId', width: 165 },
  { title: '举报原因', key: 'reasonCode', width: 115 },
  { title: '补充说明', dataIndex: 'reasonDetail', key: 'reasonDetail', ellipsis: true },
  { title: '举报时间', key: 'createdAt', width: 165 },
  { title: '操作', key: 'action', width: 220, fixed: 'right' as const }
]

const postColumns = [
  { title: '作者', dataIndex: 'authorName', key: 'authorName', width: 115 },
  { title: '城市 / 景点', key: 'place', width: 170 },
  { title: '正文摘要', dataIndex: 'content', key: 'content', ellipsis: true },
  { title: '可见性', key: 'visibility', width: 100 },
  { title: '互动 / 举报', key: 'metrics', width: 155 },
  { title: '状态', key: 'status', width: 115 },
  { title: '操作', key: 'action', width: 170, fixed: 'right' as const }
]

async function load() {
  loading.value = true
  try {
    if (activeTab.value === 'REPORTS') {
      reports.value = await api<SocialReportItem[]>('/api/v1/admin/social/reports?status=PENDING&limit=60')
    } else {
      const qs = new URLSearchParams()
      qs.set('status', activeTab.value === 'AUDITING' ? 'AUDITING' : 'ALL')
      if (filterCity.value.trim()) qs.set('cityName', filterCity.value.trim())
      if (keyword.value.trim()) qs.set('keyword', keyword.value.trim())
      posts.value = await api<SocialPostItem[]>(`/api/v1/admin/social/posts?${qs.toString()}`)
    }
  } finally {
    loading.value = false
  }
}

async function handleReport(row: SocialReportItem, action: 'HIDE_TARGET' | 'RESTORE_TARGET' | 'IGNORE') {
  await api(`/api/v1/admin/social/reports/${row.id}/handle`, {
    method: 'POST',
    body: JSON.stringify({ action })
  })
  message.success('举报已处理')
  await load()
}

async function updatePostStatus(row: SocialPostItem, status: 'PUBLISHED' | 'HIDDEN') {
  await api(`/api/v1/admin/social/posts/${row.id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ status })
  })
  message.success(status === 'PUBLISHED' ? '已恢复公开' : '已隐藏该动态')
  selectedPost.value = null
  await load()
}

watch(activeTab, load)
async function promoteImage(post: SocialPostItem, target: 'POI' | 'CITY') {
  try {
    const res = await api<{ promotedTo: string; targetName: string }>(
      `/api/v1/admin/social/posts/${post.id}/promote-image`,
      { method: 'POST', body: JSON.stringify({ target }) }
    )
    message.success(
      res.promotedTo === 'POI'
        ? `已设为景点「${res.targetName}」封面图`
        : `已加入「${res.targetName}」城市图集`
    )
  } catch (e: unknown) {
    message.error(e instanceof Error ? e.message : '操作失败')
  }
}

onMounted(() => {
  adminApi.listCities().then((list) => (allCities.value = list)).catch(() => {})
  load()
})
</script>

<template>
  <div class="space-y-4">
    <a-card size="small" :body-style="{ padding: '4px 16px' }">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <Tabs
          v-model="activeTab"
          :items="[
            { value: 'REPORTS', label: '待处理举报', count: reports.length },
            { value: 'AUDITING', label: '熔断待审动态' },
            { value: 'ALL_POSTS', label: '全部旅行动态' }
          ]"
        />
        <a-button :loading="loading" @click="load">
          <template #icon><ReloadOutlined /></template>
          刷新
        </a-button>
      </div>
    </a-card>

    <a-card v-if="activeTab !== 'REPORTS'" size="small">
      <a-space wrap>
        <a-select
          v-model:value="filterProvince"
          :options="provinceOptions"
          placeholder="全部省份"
          show-search
          allow-clear
          style="width: 150px"
          @change="onProvinceChange"
        />
        <a-select
          v-model:value="filterCity"
          :options="cityOptions"
          placeholder="全部城市"
          show-search
          allow-clear
          style="width: 170px"
          @change="load"
        />
        <a-input v-model:value="keyword" placeholder="搜索正文 / 景点" style="width: 220px" allow-clear @press-enter="load" />
        <a-button type="primary" :loading="loading" @click="load">查询</a-button>
      </a-space>
    </a-card>

    <a-card size="small" :body-style="{ padding: '0' }">
      <a-table
        v-if="activeTab === 'REPORTS'"
        :columns="reportColumns"
        :data-source="reports"
        :loading="loading"
        :scroll="{ x: 900 }"
        row-key="id"
        size="middle"
        :pagination="{ pageSize: 15 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'targetType'">
            <a-tag :color="record.targetType === 'POST' ? 'blue' : 'cyan'" class="!m-0">
              {{ record.targetType === 'POST' ? '动态' : '评论' }}
            </a-tag>
          </template>
          <template v-else-if="column.key === 'reasonCode'">
            <DictTag dict-type="REPORT_REASON" :code="record.reasonCode" />
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="font-mono text-xs text-slate-500">{{ (record.createdAt || '').slice(0, 19) }}</span>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space :size="0" split>
              <a-popconfirm title="确认隐藏被举报内容？" @confirm="handleReport(record, 'HIDE_TARGET')">
                <a-button type="link" size="small" danger>隐藏内容</a-button>
              </a-popconfirm>
              <a-button type="link" size="small" @click="handleReport(record, 'RESTORE_TARGET')">恢复公开</a-button>
              <a-button type="link" size="small" @click="handleReport(record, 'IGNORE')">忽略</a-button>
            </a-space>
          </template>
        </template>
      </a-table>

      <a-table
        v-else
        :columns="postColumns"
        :data-source="displayedPosts"
        :loading="loading"
        :scroll="{ x: 960 }"
        row-key="id"
        size="middle"
        :pagination="{ pageSize: 15 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'place'">
            <div class="font-medium">{{ record.cityName || '未标城市' }}</div>
            <div v-if="record.poiTitle" class="text-[11px] text-slate-400">{{ record.poiTitle }}</div>
          </template>
          <template v-else-if="column.key === 'visibility'">
            <DictTag dict-type="SOCIAL_VISIBILITY" :code="record.visibility" />
          </template>
          <template v-else-if="column.key === 'metrics'">
            <span class="text-xs text-slate-600">
              赞{{ record.likeCount }} · 评{{ record.commentCount }} · 藏{{ record.bookmarkCount }}
              <span v-if="record.reportCount > 0" class="ml-1 font-semibold text-rose-600">举报{{ record.reportCount }}</span>
            </span>
          </template>
          <template v-else-if="column.key === 'status'">
            <DictTag dict-type="SOCIAL_STATUS" :code="record.status" />
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space :size="0" split>
              <a-button type="link" size="small" @click="selectedPost = record">
                <template #icon><EyeOutlined /></template>
                详情
              </a-button>
              <a-button
                v-if="record.status === 'PUBLISHED'"
                type="link"
                size="small"
                danger
                @click="updatePostStatus(record, 'HIDDEN')"
              >
                <template #icon><StopOutlined /></template>
                隐藏
              </a-button>
              <a-button
                v-else
                type="link"
                size="small"
                @click="updatePostStatus(record, 'PUBLISHED')"
              >
                <template #icon><CheckCircleOutlined /></template>
                恢复
              </a-button>
            </a-space>
          </template>
        </template>
      </a-table>
    </a-card>

    <a-drawer
      :open="Boolean(selectedPost)"
      title="动态详情预览"
      width="600"
      :mask-closable="true"
      @close="selectedPost = null"
    >
      <div v-if="selectedPost" class="space-y-4">
        <a-space wrap>
          <span class="font-semibold">{{ selectedPost.authorName }}</span>
          <a-tag v-if="selectedPost.cityName" color="blue" class="!m-0">{{ selectedPost.cityName }}</a-tag>
          <a-tag v-if="selectedPost.poiTitle" color="cyan" class="!m-0">{{ selectedPost.poiTitle }}</a-tag>
          <DictTag dict-type="SOCIAL_VISIBILITY" :code="selectedPost.visibility" />
          <DictTag dict-type="SOCIAL_STATUS" :code="selectedPost.status" />
        </a-space>

        <div class="whitespace-pre-wrap rounded-md border border-slate-200 bg-slate-50 p-3 text-sm leading-relaxed">
          {{ selectedPost.content }}
        </div>

        <div v-if="selectedPost.media.length > 0" class="space-y-3">
          <div class="grid grid-cols-3 gap-2">
            <div v-for="m in selectedPost.media" :key="m.id" class="overflow-hidden rounded border">
              <video v-if="m.mediaType === 'VIDEO'" :src="m.mediaUrl" :poster="m.coverUrl || undefined" controls class="h-32 w-full object-cover" />
              <img v-else :src="m.mediaUrl" class="h-32 w-full object-cover" />
            </div>
          </div>
          <a-space wrap>
            <a-button v-if="selectedPost.poiTitle" size="small" type="primary" ghost @click="promoteImage(selectedPost, 'POI')">
              设为景点「{{ selectedPost.poiTitle }}」封面图
            </a-button>
            <a-button v-if="selectedPost.cityName" size="small" @click="promoteImage(selectedPost, 'CITY')">
              加入「{{ selectedPost.cityName }}」城市图集
            </a-button>
          </a-space>
        </div>
      </div>
    </a-drawer>
  </div>
</template>
