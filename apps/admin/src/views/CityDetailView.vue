<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  Trash2,
  Eye,
  Pencil,
  TrainFront,
  Landmark,
  Wallet,
  CloudSun,
  ShieldAlert,
  Route,
  MapPin,
  Search,
  Star,
  ExternalLink,
  Compass,
  Anchor,
  Check
} from 'lucide-vue-next'
import {
  adminApi,
  automationApi,
  type AdminCityRealtimeWeather,
  type AdminPoiItem,
  type AdminWeatherDailyRecord,
  type CityAggregateVO,
  type CityHubItem,
  type ClassicRouteItem,
  type DynamicAdvisoryItem
} from '@/lib/api'
import { dictLabel, dictOptions, dictVariant } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Input from '@/components/ui/Input.vue'
import Select from '@/components/ui/Select.vue'
import Tabs from '@/components/ui/Tabs.vue'
import Pagination from '@/components/ui/Pagination.vue'
import Drawer from '@/components/ui/Drawer.vue'
import Dialog from '@/components/ui/Dialog.vue'
import Switch from '@/components/ui/Switch.vue'
import PoiDetailDrawer, { type AnyPoiRecord } from '@/components/PoiDetailDrawer.vue'
import WeatherForecastChart from '@/components/WeatherForecastChart.vue'
import GalleryUploadField from '@/components/GalleryUploadField.vue'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const data = ref<CityAggregateVO | null>(null)
const pois = ref<AdminPoiItem[]>([])
const realtimeWeather = ref<AdminCityRealtimeWeather | null>(null)
const weatherRecords = ref<AdminWeatherDailyRecord[]>([])
const forecastWeatherRows = computed(() =>
  weatherRecords.value.filter((w) => !w.isHistory).slice(0, 7)
)
const classicRoutes = ref<ClassicRouteItem[]>([])
const cityNameToId = ref<Record<string, string>>({})

const activeTab = ref('pois')

// POI filters & pagination
const poiKeyword = ref('')
const poiKindFilter = ref('')
const poiSourceFilter = ref('')
const poiPage = ref(1)
const poiPageSize = ref(15)

const poiKindOptions = [
  { value: '', label: '全部分类' },
  { value: 'ANCHOR', label: '仅路线锚点' },
  { value: 'SPOT', label: '仅景点' },
  { value: 'FOOD', label: '仅美食' }
]
const poiSourceOptions = [
  { value: '', label: '全部来源' },
  { value: 'CURATED', label: '人工精选' },
  { value: 'OSM_T1', label: 'OSM 增量' },
  { value: 'DISABLED', label: '已停用/闭园' }
]

const filteredPois = computed(() => {
  const kw = poiKeyword.value.trim().toLowerCase()
  return pois.value.filter((p) => {
    if (kw && !p.title.toLowerCase().includes(kw) && !(p.anchorName || '').toLowerCase().includes(kw)) {
      return false
    }
    if (poiKindFilter.value === 'ANCHOR' && !p.isRouteAnchor) return false
    if (poiKindFilter.value === 'SPOT' && p.category === 'FOOD') return false
    if (poiKindFilter.value === 'FOOD' && p.category !== 'FOOD') return false
    if (poiSourceFilter.value === 'CURATED' && p.source === 'OSM_T1') return false
    if (poiSourceFilter.value === 'OSM_T1' && p.source !== 'OSM_T1') return false
    if (poiSourceFilter.value === 'DISABLED' && p.enabled) return false
    return true
  })
})

const pagedPois = computed(() => {
  const start = (poiPage.value - 1) * poiPageSize.value
  return filteredPois.value.slice(start, start + poiPageSize.value)
})

const curatedCount = computed(() => pois.value.filter((p) => p.source !== 'OSM_T1').length)
const osmCount = computed(() => pois.value.filter((p) => p.source === 'OSM_T1').length)
const anchorCount = computed(() => pois.value.filter((p) => p.isRouteAnchor).length)

watch([poiKeyword, poiKindFilter, poiSourceFilter], () => {
  poiPage.value = 1
})

const cityGalleryImages = computed<string[]>(() => {
  if (!data.value) return []
  const c = data.value.city
  const list: string[] = []
  if (c.galleryImagesJson) {
    try {
      const parsed = JSON.parse(c.galleryImagesJson)
      if (Array.isArray(parsed)) {
        for (const u of parsed) {
          if (typeof u === 'string' && u.trim() && !list.includes(u.trim())) list.push(u.trim())
        }
      }
    } catch {
      // ignore invalid json
    }
  }
  if (c.coverImageUrl && !list.includes(c.coverImageUrl)) {
    list.unshift(c.coverImageUrl)
  }
  return list
})

const savingGalleryInline = ref(false)
async function onInlineGalleryChange(nextJson: string) {
  if (!data.value) return
  savingGalleryInline.value = true
  try {
    let firstCover = data.value.city.coverImageUrl || ''
    try {
      const parsed = JSON.parse(nextJson)
      if (Array.isArray(parsed) && parsed.length > 0 && typeof parsed[0] === 'string') {
        firstCover = parsed[0]
      } else if (Array.isArray(parsed) && parsed.length === 0) {
        firstCover = ''
      }
    } catch {
      // ignore
    }
    await adminApi.saveCity({
      ...data.value.city,
      coverImageUrl: firstCover,
      galleryImagesJson: nextJson
    })
    await load()
  } finally {
    savingGalleryInline.value = false
  }
}

// Detail drawers
const selectedPoi = ref<AnyPoiRecord | null>(null)
const poiDrawerOpen = ref(false)
const selectedHub = ref<CityHubItem | null>(null)
const hubDrawerOpen = ref(false)
const selectedAdvisory = ref<DynamicAdvisoryItem | null>(null)
const advisoryDrawerOpen = ref(false)

function openPoiDetail(p: AnyPoiRecord) {
  selectedPoi.value = p
  poiDrawerOpen.value = true
}

function openHubDetail(h: CityHubItem) {
  selectedHub.value = h
  hubDrawerOpen.value = true
}

function openAdvisoryDetail(a: DynamicAdvisoryItem) {
  selectedAdvisory.value = a
  advisoryDrawerOpen.value = true
}

// Cost form
const costSaving = ref(false)
const costSaved = ref(false)
const costForm = ref({
  hotelMin: 220,
  hotelMax: 380,
  foodDailyMin: 100,
  foodDailyMax: 180,
  ticketDailyMin: 60,
  ticketDailyMax: 150,
  localTransitDaily: 35
})

const dailyEstimateMin = computed(
  () =>
    Math.round(Number(costForm.value.hotelMin || 0) / 2) +
    Number(costForm.value.foodDailyMin || 0) +
    Number(costForm.value.ticketDailyMin || 0) +
    Number(costForm.value.localTransitDaily || 0)
)
const dailyEstimateMax = computed(
  () =>
    Math.round(Number(costForm.value.hotelMax || 0) / 2) +
    Number(costForm.value.foodDailyMax || 0) +
    Number(costForm.value.ticketDailyMax || 0) +
    Number(costForm.value.localTransitDaily || 0)
)

// Edit city dialog
const editCityOpen = ref(false)
const editCitySaving = ref(false)
const cityForm = ref({
  intro: '',
  coverImageUrl: '',
  galleryImagesJson: '[]',
  popularScore: 80,
  recommendedDaysMin: 2,
  recommendedDaysMax: 3,
  cityTier: 'TIER2',
  crowdLevel: 'MEDIUM',
  enabled: true
})

const cityTierOptions = computed(() => dictOptions('CITY_TIER'))
const crowdLevelOptions = computed(() => dictOptions('CROWD_LEVEL'))

function openEditCity() {
  if (!data.value) return
  const c = data.value.city
  cityForm.value = {
    intro: c.intro || '',
    coverImageUrl: c.coverImageUrl || '',
    galleryImagesJson: c.galleryImagesJson || (c.coverImageUrl ? JSON.stringify([c.coverImageUrl]) : '[]'),
    popularScore: c.popularScore ?? 80,
    recommendedDaysMin: c.recommendedDaysMin ?? 2,
    recommendedDaysMax: c.recommendedDaysMax ?? 3,
    cityTier: c.cityTier || 'TIER2',
    crowdLevel: c.crowdLevel || 'MEDIUM',
    enabled: c.enabled
  }
  editCityOpen.value = true
}

async function saveCity() {
  if (!data.value) return
  editCitySaving.value = true
  try {
    await adminApi.saveCity({
      ...data.value.city,
      intro: cityForm.value.intro,
      coverImageUrl: cityForm.value.coverImageUrl,
      galleryImagesJson: cityForm.value.galleryImagesJson,
      popularScore: Number(cityForm.value.popularScore),
      recommendedDaysMin: Number(cityForm.value.recommendedDaysMin),
      recommendedDaysMax: Number(cityForm.value.recommendedDaysMax),
      cityTier: cityForm.value.cityTier,
      crowdLevel: cityForm.value.crowdLevel,
      enabled: cityForm.value.enabled
    })
    editCityOpen.value = false
    await load()
  } finally {
    editCitySaving.value = false
  }
}

interface ParsedRouteNode {
  name: string
  nodeType?: string
  parentCity?: string
}

function parseRouteNodes(nodesJson: string): ParsedRouteNode[] {
  try {
    const arr = JSON.parse(nodesJson)
    return Array.isArray(arr) ? arr : []
  } catch {
    return []
  }
}

const relatedRoutes = computed(() => {
  const cname = data.value?.city.cityName
  if (!cname) return []
  return classicRoutes.value.filter((r) => {
    if (r.originCity === cname) return true
    const nodes = parseRouteNodes(r.nodesJson)
    return nodes.some((n) => n.name === cname || n.parentCity === cname)
  })
})

const tabItems = computed(() => [
  { value: 'pois', label: '景点与美食', count: pois.value.length },
  { value: 'hubs', label: '交通枢纽', count: data.value?.hubs.length ?? 0 },
  { value: 'cost', label: '预算画像' },
  { value: 'weather', label: '天气预报', count: weatherRecords.value.length },
  { value: 'advisories', label: '动态预警', count: data.value?.advisories.length ?? 0 },
  { value: 'routes', label: '关联路线', count: relatedRoutes.value.length }
])

async function load() {
  const id = String(route.params.id || '')
  if (!id) return
  loading.value = true
  try {
    const agg = await adminApi.getCityAggregate(id)
    data.value = agg
    if (agg.costProfile) {
      costForm.value = {
        hotelMin: agg.costProfile.hotelMin,
        hotelMax: agg.costProfile.hotelMax,
        foodDailyMin: agg.costProfile.foodDailyMin,
        foodDailyMax: agg.costProfile.foodDailyMax,
        ticketDailyMin: agg.costProfile.ticketDailyMin,
        ticketDailyMax: agg.costProfile.ticketDailyMax,
        localTransitDaily: agg.costProfile.localTransitDaily
      }
    }
    const cname = agg.city.cityName
    const [poiList, rtList, histList, routesList, allCities] = await Promise.all([
      adminApi.listPois({ cityId: id }).catch(() => [] as AdminPoiItem[]),
      adminApi.listRealtimeWeather(cname).catch(() => [] as AdminCityRealtimeWeather[]),
      adminApi.listWeatherHistory({ cityName: cname, scope: 'ALL', limit: 21 }).catch(() => [] as AdminWeatherDailyRecord[]),
      automationApi.listClassicRoutes().catch(() => [] as ClassicRouteItem[]),
      Object.keys(cityNameToId.value).length > 0
        ? Promise.resolve(null)
        : adminApi.listCities().catch(() => [])
    ])
    // Fallback to agg.guides if listPois returned empty
    if (poiList.length > 0) {
      pois.value = poiList
    } else {
      pois.value = agg.guides.map((g) => ({
        id: g.entryId,
        cityId: id,
        cityCode: g.cityCode,
        cityName: g.cityName,
        category: g.category,
        poiType: g.poiType || 'SCENIC',
        bestTimeSlot: g.bestTimeSlot || 'ANY',
        baseScore: g.baseScore ?? 80,
        title: g.title,
        summary: g.summary,
        imageUrl: g.imageUrl,
        priceRange: g.priceRange,
        transitConvenience: g.transitConvenience,
        ticketInfo: g.ticketInfo,
        openHoursStatus: g.openHoursStatus,
        durationMin: g.durationMin,
        latitude: g.latitude,
        longitude: g.longitude,
        lockedFields: [],
        recommended: g.recommended,
        sortOrder: g.sortOrder,
        source: g.source,
        enabled: g.enabled,
        isRouteAnchor: g.isRouteAnchor,
        anchorName: g.anchorName,
        status: g.status,
        tags: []
      }))
    }
    realtimeWeather.value = rtList.find((w: AdminCityRealtimeWeather) => w.cityName === cname) ?? rtList[0] ?? null
    weatherRecords.value = histList
    classicRoutes.value = routesList
    if (allCities && Array.isArray(allCities)) {
      const m: Record<string, string> = {}
      for (const c of allCities) m[c.cityName] = String(c.id)
      cityNameToId.value = m
    }
  } finally {
    loading.value = false
  }
}

async function saveCost() {
  if (!data.value) return
  costSaving.value = true
  costSaved.value = false
  try {
    await adminApi.importCostProfiles([
      {
        cityName: data.value.city.cityName,
        hotelMin: Number(costForm.value.hotelMin),
        hotelMax: Number(costForm.value.hotelMax),
        foodDailyMin: Number(costForm.value.foodDailyMin),
        foodDailyMax: Number(costForm.value.foodDailyMax),
        ticketDailyMin: Number(costForm.value.ticketDailyMin),
        ticketDailyMax: Number(costForm.value.ticketDailyMax),
        localTransitDaily: Number(costForm.value.localTransitDaily)
      }
    ])
    costSaved.value = true
    setTimeout(() => (costSaved.value = false), 2000)
    await load()
  } finally {
    costSaving.value = false
  }
}

async function togglePoiEnabled(poi: AnyPoiRecord) {
  const id = 'id' in poi ? poi.id : poi.entryId
  await adminApi.updatePoi(id, { enabled: !poi.enabled })
  poiDrawerOpen.value = false
  await load()
}

async function deleteHub(id: number | string) {
  await adminApi.deleteHub(id)
  hubDrawerOpen.value = false
  await load()
}

async function deleteGuide(entryId: string) {
  await adminApi.deleteKbEntry(entryId)
  poiDrawerOpen.value = false
  await load()
}

async function deleteAdv(id: number | string) {
  await adminApi.deleteAdvisory(id)
  advisoryDrawerOpen.value = false
  await load()
}

function jumpToCityByName(name?: string) {
  if (!name) return
  const targetId = cityNameToId.value[name]
  if (targetId && targetId !== String(route.params.id)) {
    router.push(`/cities/${targetId}`)
  }
}

watch(
  () => route.params.id,
  () => {
    poiPage.value = 1
    poiKeyword.value = ''
    load()
  }
)

onMounted(load)
</script>

<template>
  <div v-if="data" class="space-y-5">
    <!-- 城市头部概览卡 -->
    <Card class="p-5">
      <div class="flex flex-wrap items-start justify-between gap-4">
        <div class="flex items-start gap-4">
          <Button variant="outline" size="icon" class="mt-0.5 shrink-0" @click="router.push('/cities')">
            <ArrowLeft class="h-4 w-4" />
          </Button>
          <div
            v-if="data.city.coverImageUrl"
            class="h-16 w-24 shrink-0 overflow-hidden rounded-lg border bg-muted"
          >
            <img :src="data.city.coverImageUrl" :alt="data.city.cityName" class="h-full w-full object-cover" />
          </div>
          <div
            v-else
            class="flex h-16 w-16 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-xl font-bold text-primary"
          >
            {{ data.city.cityName.slice(0, 2) }}
          </div>

          <div class="space-y-1.5">
            <div class="flex flex-wrap items-center gap-2">
              <h1 class="text-2xl font-semibold tracking-tight">{{ data.city.cityName }}</h1>
              <Badge variant="secondary">{{ data.city.province }}</Badge>
              <Badge v-if="data.city.region" variant="outline">{{ data.city.region }}</Badge>
              <Badge v-if="data.city.cityTier" :variant="dictVariant('CITY_TIER', data.city.cityTier)">
                {{ dictLabel('CITY_TIER', data.city.cityTier) }}
              </Badge>
              <Badge :variant="data.city.enabled ? 'default' : 'destructive'">
                {{ data.city.enabled ? '已启用' : '已停用' }}
              </Badge>
              <Badge v-if="data.city.adcode" variant="outline" class="font-mono text-[11px]">
                {{ data.city.adcode }}
              </Badge>
            </div>
            <p v-if="data.city.intro" class="max-w-3xl text-sm text-muted-foreground">{{ data.city.intro }}</p>
            <div class="flex flex-wrap items-center gap-4 pt-0.5 text-xs text-muted-foreground">
              <span class="inline-flex items-center gap-1">
                <Star class="h-3.5 w-3.5 text-amber-500" />
                热度 <strong class="text-foreground">{{ data.city.popularScore }}</strong>
              </span>
              <span>
                建议游玩 <strong class="text-foreground">{{ data.city.recommendedDaysMin }}–{{ data.city.recommendedDaysMax }} 天</strong>
              </span>
              <span v-if="data.city.crowdLevel">
                客流 <strong class="text-foreground">{{ dictLabel('CROWD_LEVEL', data.city.crowdLevel) }}</strong>
              </span>
              <span v-if="data.city.latitude != null && data.city.longitude != null" class="inline-flex items-center gap-1 font-mono">
                <Compass class="h-3.5 w-3.5" />
                {{ Number(data.city.latitude).toFixed(4) }}, {{ Number(data.city.longitude).toFixed(4) }}
              </span>
            </div>
          </div>
        </div>

        <div class="flex items-center gap-2">
          <Button variant="outline" size="sm" @click="router.push({ path: '/pois', query: { cityId: String(data.city.id) } })">
            <ExternalLink class="mr-1.5 h-3.5 w-3.5" />
            景点管理
          </Button>
          <Button size="sm" @click="openEditCity">
            <Pencil class="mr-1.5 h-3.5 w-3.5" />
            编辑城市
          </Button>
        </div>
      </div>

      <!-- Direct Visible City Gallery Strip + Inline Upload/Reorder/Cover Management -->
      <div class="mt-4 border-t pt-4">
        <div class="mb-2.5 flex items-center justify-between">
          <div class="flex items-center gap-2 text-xs font-medium text-muted-foreground">
            <span>城市图集（共 {{ cityGalleryImages.length }} 张 · 首张为封面）</span>
            <span v-if="savingGalleryInline" class="text-primary">保存中…</span>
          </div>
        </div>
        <GalleryUploadField
          :model-value="JSON.stringify(cityGalleryImages)"
          @update:model-value="onInlineGalleryChange"
        />
      </div>
    </Card>

    <!-- 6 项核心 KPI 聚合指标（点击直达对应 Tab） -->
    <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-6">
  <Card
        :class="`cursor-pointer p-3.5 transition-colors hover:border-primary/40 ${activeTab === 'pois' ? 'border-primary/60 bg-primary/[0.02]' : ''}`"
        @click="activeTab = 'pois'"
      >
        <div class="flex items-center justify-between text-xs text-muted-foreground">
          <span>景点与美食</span>
          <Landmark class="h-3.5 w-3.5" />
        </div>
        <div class="mt-1.5 text-xl font-semibold">{{ pois.length }}</div>
        <div class="mt-0.5 text-[11px] text-muted-foreground">精选 {{ curatedCount }} · 增量 {{ osmCount }}</div>
      </Card>

      <Card
        class="cursor-pointer p-3.5 transition-colors hover:border-primary/40"
        @click="activeTab = 'pois'; poiKindFilter = 'ANCHOR'"
      >
        <div class="flex items-center justify-between text-xs text-muted-foreground">
          <span>路线锚点</span>
          <Anchor class="h-3.5 w-3.5" />
        </div>
        <div class="mt-1.5 text-xl font-semibold">{{ anchorCount }}</div>
        <div class="mt-0.5 text-[11px] text-muted-foreground">可独立成站</div>
      </Card>

      <Card
        :class="`cursor-pointer p-3.5 transition-colors hover:border-primary/40 ${activeTab === 'hubs' ? 'border-primary/60 bg-primary/[0.02]' : ''}`"
        @click="activeTab = 'hubs'"
      >
        <div class="flex items-center justify-between text-xs text-muted-foreground">
          <span>交通枢纽</span>
          <TrainFront class="h-3.5 w-3.5" />
        </div>
        <div class="mt-1.5 text-xl font-semibold">{{ data.hubs.length }}</div>
        <div class="mt-0.5 text-[11px] text-muted-foreground">
          {{ data.hubs.slice(0, 2).map((h) => dictLabel('HUB_TYPE', h.hubType)).join(' / ') || '暂无' }}
        </div>
      </Card>

      <Card
        :class="`cursor-pointer p-3.5 transition-colors hover:border-primary/40 ${activeTab === 'cost' ? 'border-primary/60 bg-primary/[0.02]' : ''}`"
        @click="activeTab = 'cost'"
      >
        <div class="flex items-center justify-between text-xs text-muted-foreground">
          <span>日均参考</span>
          <Wallet class="h-3.5 w-3.5" />
        </div>
        <div class="mt-1.5 text-xl font-semibold">¥{{ dailyEstimateMin }}–{{ dailyEstimateMax }}</div>
        <div class="mt-0.5 text-[11px] text-muted-foreground">住宿 ¥{{ costForm.hotelMin }}–{{ costForm.hotelMax }}/晚</div>
      </Card>

      <Card
        :class="`cursor-pointer p-3.5 transition-colors hover:border-primary/40 ${activeTab === 'weather' ? 'border-primary/60 bg-primary/[0.02]' : ''}`"
        @click="activeTab = 'weather'"
      >
        <div class="flex items-center justify-between text-xs text-muted-foreground">
          <span>实时天气</span>
          <CloudSun class="h-3.5 w-3.5" />
        </div>
        <div class="mt-1.5 text-xl font-semibold">
          {{ realtimeWeather ? `${realtimeWeather.currentTemp ?? realtimeWeather.tempMax ?? '--'}°C` : '--' }}
        </div>
        <div class="mt-0.5 truncate text-[11px] text-muted-foreground">
          {{ realtimeWeather ? realtimeWeather.weatherText : '暂未同步' }}
        </div>
      </Card>

      <Card
        :class="`cursor-pointer p-3.5 transition-colors hover:border-primary/40 ${activeTab === 'advisories' ? 'border-primary/60 bg-primary/[0.02]' : ''}`"
        @click="activeTab = 'advisories'"
      >
        <div class="flex items-center justify-between text-xs text-muted-foreground">
          <span>动态预警</span>
          <ShieldAlert class="h-3.5 w-3.5" />
        </div>
        <div class="mt-1.5 text-xl font-semibold" :class="data.advisories.length > 0 && 'text-destructive'">
          {{ data.advisories.length }}
        </div>
        <div class="mt-0.5 text-[11px] text-muted-foreground">关联路线 {{ relatedRoutes.length }} 条</div>
      </Card>
    </div>

    <!-- 统一 Tabs -->
    <Tabs v-model="activeTab" :items="tabItems" />

    <!-- Tab 1: 景点与美食（含搜索、筛选、分页、点击查看详情抽屉） -->
    <Card v-if="activeTab === 'pois'" class="overflow-hidden">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b bg-muted/20 px-4 py-3">
        <div class="flex flex-wrap items-center gap-2">
          <div class="relative w-60">
            <Search class="pointer-events-none absolute left-2.5 top-2.5 h-4 w-4 text-muted-foreground" />
            <Input v-model="poiKeyword" placeholder="搜索景点或锚点名称..." class="pl-8" />
          </div>
          <Select v-model="poiKindFilter" :options="poiKindOptions" class="w-36" />
          <Select v-model="poiSourceFilter" :options="poiSourceOptions" class="w-36" />
        </div>
        <div class="text-xs text-muted-foreground">共 {{ filteredPois.length }} 条</div>
      </div>

      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">名称</th>
            <th class="px-4 py-3 font-medium">分类 / 类型</th>
            <th class="px-4 py-3 font-medium">评分</th>
            <th class="px-4 py-3 font-medium">开放时间 / 门票</th>
            <th class="px-4 py-3 font-medium">来源</th>
            <th class="px-4 py-3 font-medium">状态</th>
            <th class="px-4 py-3 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr
            v-for="p in pagedPois"
            :key="p.id"
            class="cursor-pointer transition-colors hover:bg-muted/30"
            @click="openPoiDetail(p)"
          >
            <td class="px-4 py-3">
              <div class="flex items-center gap-1.5 font-medium">
                <span>{{ p.title }}</span>
                <Badge v-if="p.isRouteAnchor" variant="default" class="px-1.5 py-0 text-[10px]">锚点</Badge>
              </div>
              <div v-if="p.summary" class="mt-0.5 max-w-md truncate text-xs text-muted-foreground">{{ p.summary }}</div>
            </td>
            <td class="whitespace-nowrap px-4 py-3">
              <Badge :variant="dictVariant('GUIDE_CATEGORY', p.category || 'SPOT')">
                {{ dictLabel('GUIDE_CATEGORY', p.category || 'SPOT') }}
              </Badge>
              <Badge v-if="p.poiType" variant="outline" class="ml-1">
                {{ dictLabel('POI_TYPE', p.poiType) }}
              </Badge>
            </td>
            <td class="whitespace-nowrap px-4 py-3 font-medium">{{ p.baseScore }}</td>
            <td class="max-w-[220px] truncate px-4 py-3 text-xs text-muted-foreground">
              {{ [p.ticketInfo, p.openHoursStatus].filter(Boolean).join(' · ') || '以现场为准' }}
            </td>
            <td class="whitespace-nowrap px-4 py-3">
              <Badge :variant="dictVariant('DATA_SOURCE', p.source)">
                {{ dictLabel('DATA_SOURCE', p.source, '精选') }}
              </Badge>
            </td>
            <td class="whitespace-nowrap px-4 py-3">
              <Badge :variant="dictVariant('POI_STATUS', p.status || (p.enabled ? 'ACTIVE' : 'INACTIVE'))">
                {{ dictLabel('POI_STATUS', p.status || (p.enabled ? 'ACTIVE' : 'INACTIVE')) }}
              </Badge>
            </td>
            <td class="whitespace-nowrap px-4 py-3 text-right" @click.stop>
              <Button variant="ghost" size="icon" class="h-7 w-7" title="查看详情" @click="openPoiDetail(p)">
                <Eye class="h-3.5 w-3.5" />
              </Button>
              <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" title="删除" @click="deleteGuide(p.id)">
                <Trash2 class="h-3.5 w-3.5" />
              </Button>
            </td>
          </tr>
          <tr v-if="pagedPois.length === 0">
            <td colspan="7" class="px-4 py-10 text-center text-sm text-muted-foreground">暂无匹配的景点或美食</td>
          </tr>
        </tbody>
      </table>

      <Pagination
        v-if="filteredPois.length > 0"
        :total="filteredPois.length"
        :page="poiPage"
        :page-size="poiPageSize"
        :page-sizes="[15, 30, 50, 100]"
        @update:page="poiPage = $event"
        @update:page-size="poiPageSize = $event"
      />
    </Card>

    <!-- Tab 2: 交通枢纽 -->
    <Card v-else-if="activeTab === 'hubs'" class="overflow-hidden">
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">枢纽名称</th>
            <th class="px-4 py-3 font-medium">类型 / 等级</th>
            <th class="px-4 py-3 font-medium">距市中心</th>
            <th class="px-4 py-3 font-medium">地铁接驳</th>
            <th class="px-4 py-3 font-medium">打车参考</th>
            <th class="px-4 py-3 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr
            v-for="h in data.hubs"
            :key="h.id"
            class="cursor-pointer transition-colors hover:bg-muted/30"
            @click="openHubDetail(h)"
          >
            <td class="px-4 py-3 font-medium">
              {{ h.hubName }}
              <Badge v-if="h.recommended" variant="default" class="ml-1.5 px-1.5 py-0 text-[10px]">推荐</Badge>
            </td>
            <td class="px-4 py-3">
              <Badge :variant="dictVariant('HUB_TYPE', h.hubType)">{{ dictLabel('HUB_TYPE', h.hubType) }}</Badge>
              <Badge variant="outline" class="ml-1">{{ dictLabel('HUB_TIER', h.hubTier) }}</Badge>
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">{{ h.distanceToCenterKm }} km</td>
            <td class="px-4 py-3 text-xs text-muted-foreground">
              {{ h.metroLines ? `${h.metroLines} · ${h.metroMinutes}分 / ¥${h.metroCost}` : '无直达地铁' }}
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">{{ h.taxiMinutes }}分 / ¥{{ h.taxiCost }}</td>
            <td class="px-4 py-3 text-right" @click.stop>
              <Button variant="ghost" size="icon" class="h-7 w-7" @click="openHubDetail(h)">
                <Eye class="h-3.5 w-3.5" />
              </Button>
              <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" @click="deleteHub(h.id)">
                <Trash2 class="h-3.5 w-3.5" />
              </Button>
            </td>
          </tr>
          <tr v-if="data.hubs.length === 0">
            <td colspan="6" class="px-4 py-8 text-center text-sm text-muted-foreground">暂无交通枢纽</td>
          </tr>
        </tbody>
      </table>
    </Card>

    <!-- Tab 3: 预算画像 -->
    <Card v-else-if="activeTab === 'cost'" class="p-5">
      <div class="mb-4 flex flex-wrap items-center justify-between gap-2">
        <div class="flex items-center gap-2">
          <span class="text-sm font-medium">消费基准参数</span>
          <Badge v-if="data.costProfile?.source" variant="outline">
            {{ dictLabel('DATA_SOURCE', data.costProfile.source) }}
          </Badge>
        </div>
        <div class="text-xs text-muted-foreground">
          人均日预算（双人拼房）：<strong class="text-sm text-foreground">¥{{ dailyEstimateMin }} – ¥{{ dailyEstimateMax }}</strong>
        </div>
      </div>
      <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">住宿下限 / 晚 (元)</label>
          <Input v-model="costForm.hotelMin" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">住宿上限 / 晚 (元)</label>
          <Input v-model="costForm.hotelMax" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">餐饮下限 / 天 (元)</label>
          <Input v-model="costForm.foodDailyMin" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">餐饮上限 / 天 (元)</label>
          <Input v-model="costForm.foodDailyMax" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">门票下限 / 天 (元)</label>
          <Input v-model="costForm.ticketDailyMin" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">门票上限 / 天 (元)</label>
          <Input v-model="costForm.ticketDailyMax" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">市内交通 / 天 (元)</label>
          <Input v-model="costForm.localTransitDaily" type="number" />
        </div>
      </div>
      <div class="mt-5 flex items-center justify-end gap-2">
        <span v-if="costSaved" class="inline-flex items-center gap-1 text-xs text-emerald-600">
          <Check class="h-3.5 w-3.5" /> 已保存
        </span>
        <Button :disabled="costSaving" @click="saveCost">{{ costSaving ? '保存中...' : '保存预算画像' }}</Button>
      </div>
    </Card>

    <!-- Tab 4: 天气预报 -->
    <Card v-else-if="activeTab === 'weather'" class="overflow-hidden">
      <div v-if="realtimeWeather" class="flex flex-wrap items-center justify-between gap-3 border-b bg-muted/20 px-4 py-3 text-sm">
        <div class="flex items-center gap-3">
          <span class="text-lg font-semibold">{{ realtimeWeather.currentTemp ?? realtimeWeather.tempMax ?? '--' }}°C</span>
          <span>{{ realtimeWeather.weatherText }}</span>
          <span class="text-xs text-muted-foreground">
            {{ realtimeWeather.tempMin ?? '--' }}°C ~ {{ realtimeWeather.tempMax ?? '--' }}°C
          </span>
        </div>
        <div class="flex items-center gap-2 text-xs text-muted-foreground">
          <Badge variant="outline">{{ dictLabel('DATA_SOURCE', realtimeWeather.source, '气象接口') }}</Badge>
          <span>{{ realtimeWeather.forecastDate || '' }}</span>
        </div>
      </div>
      <div class="border-b p-4">
        <WeatherForecastChart
          :rows="forecastWeatherRows"
          :loading="loading"
          @updated="load"
        />
      </div>
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">日期</th>
            <th class="px-4 py-3 font-medium">类型</th>
            <th class="px-4 py-3 font-medium">天气</th>
            <th class="px-4 py-3 font-medium">气温范围</th>
            <th class="px-4 py-3 font-medium">降水 / 降雪</th>
            <th class="px-4 py-3 font-medium">来源</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr v-for="w in weatherRecords" :key="w.id">
            <td class="px-4 py-2.5 font-mono text-xs">{{ w.forecastDate }}</td>
            <td class="px-4 py-2.5">
              <Badge :variant="w.isHistory ? 'outline' : 'secondary'">{{ w.isHistory ? '历史' : '预报' }}</Badge>
            </td>
            <td class="px-4 py-2.5">{{ w.weatherText }}</td>
            <td class="px-4 py-2.5 text-xs">{{ w.tempMin ?? '--' }}°C ~ {{ w.tempMax ?? '--' }}°C</td>
            <td class="px-4 py-2.5 text-xs text-muted-foreground">
              {{ w.precipitationMm ? `雨 ${w.precipitationMm}mm` : '无降水' }}
              {{ w.snowfallCm ? ` · 雪 ${w.snowfallCm}cm` : '' }}
            </td>
            <td class="px-4 py-2.5 text-xs">
              <Badge variant="outline">{{ dictLabel('DATA_SOURCE', w.source, '气象接口') }}</Badge>
            </td>
          </tr>
          <tr v-if="weatherRecords.length === 0">
            <td colspan="6" class="px-4 py-8 text-center text-sm text-muted-foreground">暂无天气记录</td>
          </tr>
        </tbody>
      </table>
    </Card>

    <!-- Tab 5: 动态预警 -->
    <div v-else-if="activeTab === 'advisories'" class="space-y-3">
      <Card
        v-for="a in data.advisories"
        :key="a.id"
        class="flex cursor-pointer items-center justify-between p-4 transition-colors hover:border-primary/40"
        @click="openAdvisoryDetail(a)"
      >
        <div class="min-w-0 flex-1">
          <div class="flex flex-wrap items-center gap-2">
            <span class="font-semibold">{{ a.targetName }}</span>
            <Badge :variant="dictVariant('ADVISORY_TYPE', a.advisoryType)">
              {{ dictLabel('ADVISORY_TYPE', a.advisoryType) }}
            </Badge>
            <Badge :variant="dictVariant('SEVERITY', a.severity)">{{ dictLabel('SEVERITY', a.severity) }}</Badge>
            <Badge variant="destructive">-{{ a.scorePenalty }}分</Badge>
            <Badge variant="outline">{{ a.validFrom }} ~ {{ a.validUntil }}</Badge>
          </div>
          <p class="mt-1 truncate text-sm text-muted-foreground">{{ a.summary }}</p>
        </div>
        <div class="flex items-center gap-1" @click.stop>
          <Button variant="ghost" size="icon" class="h-8 w-8" @click="openAdvisoryDetail(a)">
            <Eye class="h-4 w-4" />
          </Button>
          <Button variant="ghost" size="icon" class="h-8 w-8 text-destructive" @click="deleteAdv(a.id)">
            <Trash2 class="h-4 w-4" />
          </Button>
        </div>
      </Card>
      <Card v-if="data.advisories.length === 0" class="p-8 text-center text-sm text-muted-foreground">
        暂无动态预警
      </Card>
    </div>

    <!-- Tab 6: 关联经典路线 -->
    <div v-else class="space-y-3">
      <Card v-for="r in relatedRoutes" :key="r.id" class="p-4">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex flex-wrap items-center gap-2">
            <Route class="h-4 w-4 text-primary" />
            <span class="font-semibold">{{ r.title }}</span>
            <Badge :variant="dictVariant('TRANSPORT_MODE', r.transportMode)">
              {{ dictLabel('TRANSPORT_MODE', r.transportMode) }}
            </Badge>
            <Badge variant="outline">{{ r.minDays }}–{{ r.maxDays }} 天</Badge>
            <Badge v-if="r.roundTrip" variant="secondary">环线</Badge>
          </div>
          <span class="text-xs text-muted-foreground">热度 {{ r.popularity }}</span>
        </div>
        <p v-if="r.summary" class="mt-1.5 text-xs text-muted-foreground">{{ r.summary }}</p>
        <div class="mt-3 flex flex-wrap items-center gap-1.5">
          <template v-for="(node, idx) in parseRouteNodes(r.nodesJson)" :key="`${r.id}-${idx}`">
            <button
              type="button"
              class="inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-xs transition-colors hover:border-primary hover:text-primary"
              :class="(node.name === data.city.cityName || node.parentCity === data.city.cityName) && 'border-primary bg-primary/10 font-medium text-primary'"
              @click="jumpToCityByName(node.parentCity || node.name)"
            >
              <MapPin class="h-3 w-3" />
              {{ node.name }}
              <span v-if="node.nodeType === 'SCENIC_ANCHOR' && node.parentCity && !node.name.includes(node.parentCity)" class="opacity-70">
                · {{ node.parentCity }}
              </span>
            </button>
            <span v-if="idx < parseRouteNodes(r.nodesJson).length - 1" class="text-xs text-muted-foreground">→</span>
          </template>
        </div>
      </Card>
      <Card v-if="relatedRoutes.length === 0" class="p-8 text-center text-sm text-muted-foreground">
        暂无关联经典路线
      </Card>
    </div>

    <!-- 景点详情抽屉 -->
    <PoiDetailDrawer
      v-model:open="poiDrawerOpen"
      :poi="selectedPoi"
      @toggle-enabled="togglePoiEnabled"
    />

    <!-- 交通枢纽详情抽屉 -->
    <Drawer
      v-model:open="hubDrawerOpen"
      :title="selectedHub?.hubName || '枢纽详情'"
      :subtitle="selectedHub?.cityName || ''"
      width-class="max-w-md"
    >
      <template #badges v-if="selectedHub">
        <Badge :variant="dictVariant('HUB_TYPE', selectedHub.hubType)">{{ dictLabel('HUB_TYPE', selectedHub.hubType) }}</Badge>
        <Badge variant="outline">{{ dictLabel('HUB_TIER', selectedHub.hubTier) }}</Badge>
        <Badge v-if="selectedHub.recommended" variant="default">推荐枢纽</Badge>
      </template>
      <div v-if="selectedHub" class="grid grid-cols-2 gap-3 rounded-lg border p-4 text-xs">
        <div>
          <div class="text-muted-foreground">距市中心</div>
          <div class="mt-0.5 font-medium">{{ selectedHub.distanceToCenterKm }} km</div>
        </div>
        <div>
          <div class="text-muted-foreground">经纬度</div>
          <div class="mt-0.5 font-mono font-medium">{{ selectedHub.latitude.toFixed(5) }}, {{ selectedHub.longitude.toFixed(5) }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-muted-foreground">地铁接驳</div>
          <div class="mt-0.5 font-medium">
            {{ selectedHub.metroLines ? `${selectedHub.metroLines}（约 ${selectedHub.metroMinutes} 分钟 / ¥${selectedHub.metroCost}）` : '无直达地铁' }}
          </div>
        </div>
        <div>
          <div class="text-muted-foreground">打车耗时</div>
          <div class="mt-0.5 font-medium">约 {{ selectedHub.taxiMinutes }} 分钟</div>
        </div>
        <div>
          <div class="text-muted-foreground">打车预估</div>
          <div class="mt-0.5 font-medium">约 ¥{{ selectedHub.taxiCost }}</div>
        </div>
        <div>
          <div class="text-muted-foreground">状态</div>
          <div class="mt-0.5 font-medium">{{ selectedHub.enabled ? '已启用' : '已停用' }}</div>
        </div>
      </div>
      <template #footer v-if="selectedHub">
        <Button variant="destructive" size="sm" @click="deleteHub(selectedHub.id)">删除枢纽</Button>
      </template>
    </Drawer>

    <!-- 动态预警详情抽屉 -->
    <Drawer
      v-model:open="advisoryDrawerOpen"
      :title="selectedAdvisory?.targetName || '预警详情'"
      :subtitle="selectedAdvisory?.cityName || ''"
      width-class="max-w-md"
    >
      <template #badges v-if="selectedAdvisory">
        <Badge :variant="dictVariant('ADVISORY_TYPE', selectedAdvisory.advisoryType)">
          {{ dictLabel('ADVISORY_TYPE', selectedAdvisory.advisoryType) }}
        </Badge>
        <Badge :variant="dictVariant('SEVERITY', selectedAdvisory.severity)">
          {{ dictLabel('SEVERITY', selectedAdvisory.severity) }}
        </Badge>
        <Badge variant="destructive">-{{ selectedAdvisory.scorePenalty }}分</Badge>
      </template>
      <div v-if="selectedAdvisory" class="space-y-4 text-sm">
        <div class="rounded-lg border bg-muted/20 p-3.5 leading-relaxed">{{ selectedAdvisory.summary }}</div>
        <div class="grid grid-cols-2 gap-3 rounded-lg border p-3.5 text-xs">
          <div>
            <div class="text-muted-foreground">生效日期</div>
            <div class="mt-0.5 font-medium">{{ selectedAdvisory.validFrom }}</div>
          </div>
          <div>
            <div class="text-muted-foreground">失效日期</div>
            <div class="mt-0.5 font-medium">{{ selectedAdvisory.validUntil }}</div>
          </div>
          <div>
            <div class="text-muted-foreground">对象类型</div>
            <div class="mt-0.5 font-medium">{{ dictLabel('MODULE_TYPE', selectedAdvisory.targetType, '综合') }}</div>
          </div>
          <div>
            <div class="text-muted-foreground">数据来源</div>
            <div class="mt-0.5 font-medium">{{ dictLabel('DATA_SOURCE', selectedAdvisory.source) }}</div>
          </div>
        </div>
      </div>
      <template #footer v-if="selectedAdvisory">
        <Button variant="destructive" size="sm" @click="deleteAdv(selectedAdvisory.id)">删除预警</Button>
      </template>
    </Drawer>

    <!-- 编辑城市弹窗 -->
    <Dialog v-model:open="editCityOpen" :title="`编辑城市 · ${data.city.cityName}`" max-width-class="max-w-2xl">
      <div class="space-y-4 text-sm">
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">城市图集（首张自动作为封面）</label>
          <GalleryUploadField
            v-model="cityForm.galleryImagesJson"
            @cover-change="(url) => (cityForm.coverImageUrl = url)"
          />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">城市简介</label>
          <textarea
            v-model="cityForm.intro"
            rows="3"
            class="w-full rounded-md border border-input bg-background px-3 py-2 text-sm outline-none focus-visible:ring-1 focus-visible:ring-ring"
          />
        </div>
        <div class="grid grid-cols-3 gap-3">
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">热度评分</label>
            <Input v-model="cityForm.popularScore" type="number" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">最少天数</label>
            <Input v-model="cityForm.recommendedDaysMin" type="number" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">最多天数</label>
            <Input v-model="cityForm.recommendedDaysMax" type="number" />
          </div>
        </div>
        <div class="grid grid-cols-2 gap-3">
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">城市等级</label>
            <Select v-model="cityForm.cityTier" :options="cityTierOptions" class="w-full" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">客流水平</label>
            <Select v-model="cityForm.crowdLevel" :options="crowdLevelOptions" class="w-full" />
          </div>
        </div>
        <div class="flex items-center justify-between rounded-lg border px-3 py-2.5">
          <span class="text-xs font-medium">启用状态</span>
          <Switch :checked="cityForm.enabled" @update:checked="cityForm.enabled = $event" />
        </div>
      </div>
      <template #footer>
        <Button variant="outline" size="sm" @click="editCityOpen = false">取消</Button>
        <Button size="sm" :disabled="editCitySaving" @click="saveCity">
          {{ editCitySaving ? '保存中...' : '保存' }}
        </Button>
      </template>
    </Dialog>
  </div>
  <div v-else-if="loading" class="py-20 text-center text-sm text-muted-foreground">加载中...</div>
</template>
