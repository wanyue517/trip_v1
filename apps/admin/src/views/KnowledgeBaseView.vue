<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Upload, Search } from 'lucide-vue-next'
import { adminApi, type CityProfileItem, type KbGuideEntry } from '@/lib/api'
import { dictLabel, dictVariant } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Select from '@/components/ui/Select.vue'
import Pagination from '@/components/ui/Pagination.vue'
import PoiDetailDrawer, { type AnyPoiRecord } from '@/components/PoiDetailDrawer.vue'

const entries = ref<KbGuideEntry[]>([])
const allCities = ref<CityProfileItem[]>([])
const loading = ref(false)
const filterProvince = ref('')
const filterCity = ref('')
const filterCategory = ref('')
const page = ref(1)
const pageSize = ref(20)
const kbSortBy = ref('CITY_ASC')
const kbSortOptions = [
  { value: 'CITY_ASC', label: '按城市拼音 A→Z' },
  { value: 'TITLE_ASC', label: '按名称拼音 A→Z' },
  { value: 'CATEGORY_ASC', label: '按分类排序' }
]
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
  for (const c of allCities.value) {
    m[c.cityName] = c.province || ''
    if (c.cityCode) m[c.cityCode] = c.province || ''
  }
  return m
})
const cityOptions = computed(() => [
  { value: '', label: '全部城市' },
  ...allCities.value
    .filter((c) => !filterProvince.value || c.province === filterProvince.value)
    .sort((a, b) => a.cityName.localeCompare(b.cityName, 'zh-CN'))
    .map((c) => ({ value: c.cityCode || c.cityName, label: filterProvince.value ? c.cityName : `${c.cityName} (${c.province})` }))
])
function onProvinceChange() {
  if (filterCity.value && filterProvince.value && cityToProvince.value[filterCity.value] !== filterProvince.value) {
    filterCity.value = ''
  }
  page.value = 1
  load()
}
const sortedEntries = computed(() => {
  const list = filterProvince.value
    ? entries.value.filter(
        (e) =>
          (cityToProvince.value[e.cityName || ''] || cityToProvince.value[e.cityCode || ''] || '') === filterProvince.value
      )
    : entries.value
  return [...list].sort((a, b) => {
    switch (kbSortBy.value) {
      case 'TITLE_ASC':
        return (a.title || '').localeCompare(b.title || '', 'zh-CN')
      case 'CATEGORY_ASC':
        return (a.category || '').localeCompare(b.category || '')
      default:
        return (a.cityName || '').localeCompare(b.cityName || '', 'zh-CN')
    }
  })
})
const pagedEntries = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return sortedEntries.value.slice(start, start + pageSize.value)
})
const categoryOptions = [
  { value: '', label: '全部分类' },
  { value: 'SPOT', label: '景点' },
  { value: 'FOOD', label: '美食' },
  { value: 'REST', label: '休闲歇脚' },
  { value: 'HOTEL_ZONE', label: '住宿片区' }
]
const selectedEntry = ref<AnyPoiRecord | null>(null)
const drawerOpen = ref(false)
function openDetail(item: KbGuideEntry) {
  selectedEntry.value = item
  drawerOpen.value = true
}
const showImport = ref(false)
const jsonInput = ref(
  JSON.stringify(
    [
      {
        cityCode: 'CN-TYN',
        cityName: '太原',
        category: 'SPOT',
        title: '晋祠博物馆',
        summary: '北宋圣母殿与侍女彩塑',
        ticketInfo: '80元',
        openHoursStatus: '08:30-17:30',
        durationMin: 180,
        recommended: true
      }
    ],
    null,
    2
  )
)
const importError = ref('')

async function load() {
  page.value = 1
  loading.value = true
  try {
    entries.value = await adminApi.listKbEntries(
      filterCity.value.trim() || undefined,
      filterCategory.value || undefined
    )
  } finally {
    loading.value = false
  }
}

async function importJson() {
  importError.value = ''
  try {
    const parsed = JSON.parse(jsonInput.value)
    const list = Array.isArray(parsed) ? parsed : [parsed]
    await adminApi.importKbEntries(list)
    showImport.value = false
    await load()
  } catch (e) {
    importError.value = e instanceof Error ? e.message : '导入失败'
  }
}

async function remove(id: string) {
  await adminApi.deleteKbEntry(id)
  entries.value = entries.value.filter((item) => item.entryId !== id)
}

onMounted(() => {
  adminApi.listCities().then((list) => (allCities.value = list)).catch(() => {})
  load()
})
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">城市知识库</h1>
      <Button @click="showImport = !showImport">
        <Upload class="h-4 w-4" />
        <span>批量导入</span>
      </Button>
    </div>

    <Card v-if="showImport" class="space-y-3 p-5">
      <textarea
        v-model="jsonInput"
        rows="8"
        class="w-full rounded-md border border-input bg-card p-3 font-mono text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      />
      <p v-if="importError" class="text-xs text-destructive">{{ importError }}</p>
      <div class="flex justify-end gap-2">
        <Button variant="outline" @click="showImport = false">取消</Button>
        <Button @click="importJson">确认导入</Button>
      </div>
    </Card>

    <a-card size="small">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <a-space wrap>
          <Select v-model="filterProvince" :options="provinceOptions" searchable class="w-40" @change="onProvinceChange" />
          <Select v-model="filterCity" :options="cityOptions" searchable class="w-44" @change="load" />
          <Select v-model="filterCategory" :options="categoryOptions" class="w-36" />
          <Select v-model="kbSortBy" :options="kbSortOptions" class="w-40" @change="page = 1" />
          <Button @click="load">
            <Search class="h-4 w-4" />
            <span>查询</span>
          </Button>
        </a-space>
        <Button @click="showImport = !showImport">
          <Upload class="h-4 w-4" />
          <span>批量导入</span>
        </Button>
      </div>
    </a-card>

    <a-spin :spinning="loading">
    <Card class="overflow-hidden">
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">城市</th>
            <th class="px-4 py-3 font-medium">分类</th>
            <th class="px-4 py-3 font-medium">名称</th>
            <th class="px-4 py-3 font-medium">营业 / 票价</th>
            <th class="px-4 py-3 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr
            v-for="item in pagedEntries"
            :key="item.entryId"
            class="cursor-pointer hover:bg-muted/30"
            @click="openDetail(item)"
          >
            <td class="px-4 py-3 font-medium">{{ item.cityName }}</td>
            <td class="px-4 py-3">
              <Badge :variant="dictVariant('GUIDE_CATEGORY', item.category)">
                {{ dictLabel('GUIDE_CATEGORY', item.category) }}
              </Badge>
            </td>
            <td class="px-4 py-3">
              <div class="font-medium">{{ item.title }}</div>
              <div v-if="item.summary" class="max-w-md truncate text-xs text-muted-foreground">{{ item.summary }}</div>
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">
              {{ [item.ticketInfo, item.openHoursStatus].filter(Boolean).join(' · ') || '以现场为准' }}
            </td>
            <td class="sticky right-0 bg-white px-4 py-3 text-right shadow-[-6px_0_10px_-6px_rgba(0,0,0,0.08)]" @click.stop>
              <a-space :size="0" split>
                <a-button type="link" size="small" @click="openDetail(item)">详情</a-button>
                <a-button type="link" size="small" danger @click="remove(item.entryId)">删除</a-button>
              </a-space>
            </td>
          </tr>
          <tr v-if="!loading && pagedEntries.length === 0">
            <td colspan="5" class="px-4 py-10 text-center text-sm text-muted-foreground">暂无数据</td>
          </tr>
        </tbody>
      </table>
      <Pagination
        v-if="entries.length > 0"
        :total="entries.length"
        :page="page"
        :page-size="pageSize"
        @update:page="page = $event"
        @update:page-size="pageSize = $event"
      />
    </Card>
    </a-spin>

    <PoiDetailDrawer v-model:open="drawerOpen" :poi="selectedEntry" />
  </div>
</template>
