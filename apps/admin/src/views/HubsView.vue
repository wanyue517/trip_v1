<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Upload, Search, RotateCcw } from 'lucide-vue-next'
import { adminApi, type CityHubItem, type CityProfileItem } from '@/lib/api'
import { dictLabel, dictVariant } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Select from '@/components/ui/Select.vue'
import Drawer from '@/components/ui/Drawer.vue'
import Pagination from '@/components/ui/Pagination.vue'

const hubTypeOptions = [
  { value: '', label: '全部类型' },
  { value: 'HSR', label: '高铁站' },
  { value: 'TRAIN', label: '火车站' },
  { value: 'AIRPORT', label: '机场' },
  { value: 'BUS', label: '客运站' },
  { value: 'PORT', label: '港口码头' }
]
const selectedHub = ref<CityHubItem | null>(null)
const hubDrawerOpen = ref(false)
function openHub(h: CityHubItem) {
  selectedHub.value = h
  hubDrawerOpen.value = true
}

const hubs = ref<CityHubItem[]>([])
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
function onProvinceChange() {
  if (filterCity.value && filterProvince.value && cityToProvince.value[filterCity.value] !== filterProvince.value) {
    filterCity.value = ''
  }
  page.value = 1
  load()
}
const loading = ref(false)
const filterProvince = ref('')
const filterCity = ref('')
const filterType = ref('')
const page = ref(1)
const pageSize = ref(20)
const hubSortBy = ref('CITY_ASC')
const hubSortOptions = [
  { value: 'CITY_ASC', label: '按城市拼音 A→Z' },
  { value: 'NAME_ASC', label: '按枢纽名称 A→Z' },
  { value: 'TYPE_ASC', label: '按枢纽类型排序' },
  { value: 'DIST_ASC', label: '按距市中心由近到远' }
]
const sortedHubs = computed(() => {
  const list = filterProvince.value
    ? hubs.value.filter((h) => cityToProvince.value[h.cityName || ''] === filterProvince.value)
    : hubs.value
  return [...list].sort((a, b) => {
    switch (hubSortBy.value) {
      case 'NAME_ASC':
        return (a.hubName || '').localeCompare(b.hubName || '', 'zh-CN')
      case 'TYPE_ASC':
        return (a.hubType || '').localeCompare(b.hubType || '')
      case 'DIST_ASC':
        return (a.distanceToCenterKm ?? 999) - (b.distanceToCenterKm ?? 999)
      default:
        return (a.cityName || '').localeCompare(b.cityName || '', 'zh-CN')
    }
  })
})
const pagedHubs = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return sortedHubs.value.slice(start, start + pageSize.value)
})
const showImport = ref(false)
const importError = ref('')
const jsonInput = ref(
  JSON.stringify(
    [
      {
        cityCode: 'CN-XIY',
        cityName: '西安',
        hubName: '西安北站',
        hubType: 'HSR',
        hubTier: 'MAIN',
        latitude: 34.3766,
        longitude: 108.9389,
        distanceToCenterKm: 13.5,
        metroLines: '2号线/4号线/14号线',
        metroMinutes: 25,
        metroCost: 5,
        taxiMinutes: 30,
        taxiCost: 40
      },
      {
        cityCode: 'CN-XIY',
        cityName: '西安',
        hubName: '西安站',
        hubType: 'TRAIN',
        hubTier: 'CORE',
        latitude: 34.2775,
        longitude: 108.9628,
        distanceToCenterKm: 2.8,
        metroLines: '4号线',
        metroMinutes: 12,
        metroCost: 3,
        taxiMinutes: 12,
        taxiCost: 15
      }
    ],
    null,
    2
  )
)

const tierLabel: Record<string, string> = {
  CORE: '市中心',
  MAIN: '主枢纽',
  SUBURB: '远郊'
}

async function load() {
  page.value = 1
  loading.value = true
  try {
    hubs.value = await adminApi.listHubs(
      filterCity.value.trim() || undefined,
      filterType.value || undefined
    )
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filterProvince.value = ''
  filterCity.value = ''
  filterType.value = ''
  load()
}

async function importJson() {
  importError.value = ''
  try {
    const parsed = JSON.parse(jsonInput.value)
    const list = Array.isArray(parsed) ? parsed : [parsed]
    await adminApi.importHubs(list)
    showImport.value = false
    await load()
  } catch (e) {
    importError.value = e instanceof Error ? e.message : '导入失败'
  }
}

async function remove(id: number | string) {
  await adminApi.deleteHub(id)
  hubs.value = hubs.value.filter((h) => h.id !== id)
}

onMounted(() => {
  adminApi.listCities().then((list) => (allCities.value = list)).catch(() => {})
  load()
})
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">交通枢纽</h1>
      <Button @click="showImport = !showImport">
        <Upload class="h-4 w-4" />
        <span>批量导入</span>
      </Button>
    </div>

    <Card v-if="showImport" class="space-y-3 p-5">
      <textarea
        v-model="jsonInput"
        rows="10"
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
          <Select v-model="filterType" :options="hubTypeOptions" class="w-36" />
          <Select v-model="hubSortBy" :options="hubSortOptions" class="w-44" @change="page = 1" />
          <Button @click="load">
            <Search class="h-4 w-4" />
            <span>查询</span>
          </Button>
          <Button variant="outline" @click="resetFilters">
            <RotateCcw class="h-4 w-4" />
            <span>重置</span>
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
      <div class="overflow-x-auto">
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr class="whitespace-nowrap">
            <th class="px-4 py-3 font-medium">城市 / 枢纽</th>
            <th class="px-4 py-3 font-medium">类型 / 位置</th>
            <th class="px-4 py-3 font-medium">地铁接驳</th>
            <th class="px-4 py-3 font-medium">打车进城</th>
            <th class="px-4 py-3 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr v-for="h in pagedHubs" :key="h.id" class="cursor-pointer hover:bg-muted/30" @click="openHub(h)">
            <td class="px-4 py-3">
              <div class="font-medium">{{ h.cityName }} · {{ h.hubName }}</div>
              <div class="font-mono text-xs text-muted-foreground">
                {{ h.latitude.toFixed(4) }}, {{ h.longitude.toFixed(4) }}
              </div>
            </td>
            <td class="px-4 py-3">
              <div class="flex items-center gap-1.5">
                <Badge :variant="dictVariant('HUB_TYPE', h.hubType)">{{ dictLabel('HUB_TYPE', h.hubType) }}</Badge>
                <Badge :variant="h.hubTier === 'SUBURB' ? 'warning' : 'success'">
                  {{ tierLabel[h.hubTier] || dictLabel('HUB_TIER', h.hubTier) }}
                </Badge>
              </div>
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">
              {{ h.metroLines ? `${h.metroLines} · ${h.metroMinutes}分 / ¥${h.metroCost}` : '无直达地铁' }}
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">
              {{ h.taxiMinutes }}分 / ¥{{ h.taxiCost }}
            </td>
            <td class="sticky right-0 bg-white px-4 py-3 text-right shadow-[-6px_0_10px_-6px_rgba(0,0,0,0.08)]" @click.stop>
              <a-space :size="0" split>
                <a-button type="link" size="small" @click="openHub(h)">详情</a-button>
                <a-button type="link" size="small" danger @click="remove(h.id)">删除</a-button>
              </a-space>
            </td>
          </tr>
          <tr v-if="!loading && pagedHubs.length === 0">
            <td colspan="5" class="px-4 py-10 text-center text-sm text-muted-foreground">暂无枢纽数据</td>
          </tr>
        </tbody>
      </table>
      </div>
      <Pagination
        :total="hubs.length"
        :page="page"
        :page-size="pageSize"
        @update:page="page = $event"
        @update:page-size="pageSize = $event"
      />
    </Card>
    </a-spin>

    <Drawer
      v-model:open="hubDrawerOpen"
      :title="selectedHub?.hubName || '枢纽详情'"
      :subtitle="selectedHub?.cityName || ''"
      width-class="max-w-md"
    >
      <template #badges v-if="selectedHub">
        <Badge :variant="dictVariant('HUB_TYPE', selectedHub.hubType)">{{ dictLabel('HUB_TYPE', selectedHub.hubType) }}</Badge>
        <Badge variant="outline">{{ tierLabel[selectedHub.hubTier] || dictLabel('HUB_TIER', selectedHub.hubTier) }}</Badge>
        <Badge v-if="selectedHub.recommended" variant="default">推荐枢纽</Badge>
      </template>
      <div v-if="selectedHub" class="grid grid-cols-2 gap-3 rounded-lg border p-4 text-xs">
        <div><div class="text-muted-foreground">距市中心</div><div class="mt-0.5 font-medium">{{ selectedHub.distanceToCenterKm }} km</div></div>
        <div><div class="text-muted-foreground">经纬度</div><div class="mt-0.5 font-mono font-medium">{{ selectedHub.latitude.toFixed(5) }}, {{ selectedHub.longitude.toFixed(5) }}</div></div>
        <div class="col-span-2"><div class="text-muted-foreground">地铁接驳</div><div class="mt-0.5 font-medium">{{ selectedHub.metroLines ? `${selectedHub.metroLines}（约 ${selectedHub.metroMinutes} 分钟 / ¥${selectedHub.metroCost}）` : '无直达地铁' }}</div></div>
        <div><div class="text-muted-foreground">打车耗时</div><div class="mt-0.5 font-medium">约 {{ selectedHub.taxiMinutes }} 分钟</div></div>
        <div><div class="text-muted-foreground">打车预估</div><div class="mt-0.5 font-medium">约 ¥{{ selectedHub.taxiCost }}</div></div>
        <div><div class="text-muted-foreground">状态</div><div class="mt-0.5 font-medium">{{ selectedHub.enabled ? '已启用' : '已停用' }}</div></div>
      </div>
      <template #footer v-if="selectedHub">
        <Button variant="destructive" size="sm" @click="remove(selectedHub.id); hubDrawerOpen = false">删除枢纽</Button>
      </template>
    </Drawer>
  </div>
</template>
