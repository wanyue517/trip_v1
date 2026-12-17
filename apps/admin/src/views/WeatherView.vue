<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  CloudSun,
  Snowflake,
  CloudRain,
  Sun,
  RefreshCw,
  Search,
  Pencil,
  Check,
  X,
  Droplets,
  Calendar,
  History
} from 'lucide-vue-next'
import { adminApi, type AdminCityRealtimeWeather, type AdminWeatherDailyRecord } from '@/lib/api'
import { dictLabel } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'
import Select from '@/components/ui/Select.vue'
import Pagination from '@/components/ui/Pagination.vue'

const REGIONS = ['华北', '东北', '华东', '华中', '华南', '西南', '西北']
const regionOptions = [{ value: '', label: '全部大区' }, ...REGIONS.map((r) => ({ value: r, label: r }))]

const realtimeList = ref<AdminCityRealtimeWeather[]>([])
const selectedCityName = ref<string>('')
const cityForecastRows = ref<AdminWeatherDailyRecord[]>([])
const cityHistoryRows = ref<AdminWeatherDailyRecord[]>([])

const searchKeyword = ref('')
const filterRegion = ref('')
const filterFlag = ref<'ALL' | 'SNOW' | 'RAIN' | 'WARM'>('ALL')

const syncing = ref(false)
const syncBanner = ref('')
const loadingCity = ref(false)

const historyPage = ref(1)
const historyPageSize = ref(10)

const editingId = ref<string | null>(null)
const editForm = ref({
  weatherText: '',
  tempMin: 0,
  tempMax: 0,
  precipitationMm: 0,
  snowfallCm: 0
})

const filteredCities = computed(() => {
  const kw = searchKeyword.value.trim()
  return realtimeList.value.filter((c) => {
    if (filterRegion.value && (c.region || '') !== filterRegion.value) return false
    if (filterFlag.value === 'SNOW' && !c.isSnowing) return false
    if (filterFlag.value === 'RAIN' && !c.isRainy) return false
    if (filterFlag.value === 'WARM' && !c.isWarm) return false
    if (kw && !c.cityName.includes(kw) && !c.province.includes(kw)) return false
    return true
  })
})

const selectedCity = computed(() =>
  realtimeList.value.find((c) => c.cityName === selectedCityName.value) || null
)

const snowCount = computed(() => realtimeList.value.filter((c) => c.isSnowing).length)
const rainCount = computed(() => realtimeList.value.filter((c) => c.isRainy).length)
const warmCount = computed(() => realtimeList.value.filter((c) => c.isWarm).length)

const pagedHistory = computed(() => {
  const start = (historyPage.value - 1) * historyPageSize.value
  return cityHistoryRows.value.slice(start, start + historyPageSize.value)
})

async function loadRealtime() {
  realtimeList.value = await adminApi.listRealtimeWeather()
  if (!selectedCityName.value && realtimeList.value.length > 0) {
    await selectCity(realtimeList.value[0].cityName)
  } else if (selectedCityName.value) {
    await loadSelectedCityWeather(selectedCityName.value)
  }
}

async function selectCity(cityName: string) {
  selectedCityName.value = cityName
  editingId.value = null
  historyPage.value = 1
  await loadSelectedCityWeather(cityName)
}

async function loadSelectedCityWeather(cityName: string) {
  loadingCity.value = true
  try {
    const [forecast, history] = await Promise.all([
      adminApi.listWeatherHistory({ cityName, scope: 'FORECAST', limit: 14 }),
      adminApi.listWeatherHistory({ cityName, scope: 'HISTORY', limit: 120 })
    ])
    cityForecastRows.value = forecast.filter((r) => r.cityName === cityName).slice(0, 7)
    cityHistoryRows.value = history.filter((r) => r.cityName === cityName)
  } finally {
    loadingCity.value = false
  }
}

async function triggerSync() {
  syncing.value = true
  syncBanner.value = ''
  try {
    const res = await adminApi.refreshAllWeather()
    syncBanner.value = `已同步 ${res.updatedCities} 个城市的 7 日最新预报并刷新气象标签`
    await loadRealtime()
  } catch (e: unknown) {
    syncBanner.value = e instanceof Error ? e.message : '同步失败'
  } finally {
    syncing.value = false
  }
}

function startEdit(row: AdminWeatherDailyRecord) {
  editingId.value = row.id
  editForm.value = {
    weatherText: row.weatherText || '',
    tempMin: Number(row.tempMin ?? 0),
    tempMax: Number(row.tempMax ?? 0),
    precipitationMm: Number(row.precipitationMm ?? 0),
    snowfallCm: Number(row.snowfallCm ?? 0)
  }
}

async function saveEdit(id: string) {
  await adminApi.updateWeatherDaily(id, {
    weatherText: editForm.value.weatherText.trim(),
    tempMin: Number(editForm.value.tempMin),
    tempMax: Number(editForm.value.tempMax),
    precipitationMm: Number(editForm.value.precipitationMm),
    snowfallCm: Number(editForm.value.snowfallCm)
  })
  editingId.value = null
  await loadRealtime()
}

function formatShortDate(iso: string) {
  const parts = iso.split('-')
  return parts.length === 3 ? `${parts[1]}/${parts[2]}` : iso
}

function isRowSnow(row: AdminWeatherDailyRecord) {
  return (row.snowfallCm ?? 0) > 0 || (row.weatherText || '').includes('雪')
}

function isRowRain(row: AdminWeatherDailyRecord) {
  return (row.precipitationMm ?? 0) >= 2 || (row.weatherText || '').includes('雨')
}

onMounted(loadRealtime)
</script>

<template>
  <div class="space-y-4">
    <!-- Top Compact KPI & Sync Bar -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="flex flex-wrap items-center gap-2">
        <button
          class="inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors"
          :class="filterFlag === 'ALL' ? 'border-primary bg-primary/10 text-primary' : 'bg-card text-muted-foreground hover:text-foreground'"
          @click="filterFlag = 'ALL'"
        >
          <span>全部城市</span>
          <span class="font-mono font-semibold">{{ realtimeList.length }}</span>
        </button>
        <button
          class="inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors"
          :class="filterFlag === 'SNOW' ? 'border-sky-500 bg-sky-50 text-sky-700' : 'bg-card text-muted-foreground hover:text-foreground'"
          @click="filterFlag = filterFlag === 'SNOW' ? 'ALL' : 'SNOW'"
        >
          <Snowflake class="h-3.5 w-3.5 text-sky-500" />
          <span>降雪</span>
          <span class="font-mono font-semibold">{{ snowCount }}</span>
        </button>
        <button
          class="inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors"
          :class="filterFlag === 'RAIN' ? 'border-blue-500 bg-blue-50 text-blue-700' : 'bg-card text-muted-foreground hover:text-foreground'"
          @click="filterFlag = filterFlag === 'RAIN' ? 'ALL' : 'RAIN'"
        >
          <CloudRain class="h-3.5 w-3.5 text-blue-500" />
          <span>降雨</span>
          <span class="font-mono font-semibold">{{ rainCount }}</span>
        </button>
        <button
          class="inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors"
          :class="filterFlag === 'WARM' ? 'border-amber-500 bg-amber-50 text-amber-700' : 'bg-card text-muted-foreground hover:text-foreground'"
          @click="filterFlag = filterFlag === 'WARM' ? 'ALL' : 'WARM'"
        >
          <Sun class="h-3.5 w-3.5 text-amber-500" />
          <span>暖冬 ≥20℃</span>
          <span class="font-mono font-semibold">{{ warmCount }}</span>
        </button>
      </div>

      <Button :disabled="syncing" size="sm" @click="triggerSync">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': syncing }" />
        <span>{{ syncing ? '同步中…' : '立即同步全量天气' }}</span>
      </Button>
    </div>

    <div v-if="syncBanner" class="rounded-lg bg-primary/10 px-4 py-2 text-xs font-medium text-primary">
      {{ syncBanner }}
    </div>

    <!-- Master-Detail Weather Workbench (No more unreadable flat 300-row table!) -->
    <div class="grid gap-4 lg:grid-cols-[320px_minmax(0,1fr)]">
      <!-- Left Pane: City Realtime Weather List -->
      <Card class="flex h-[calc(100vh-210px)] min-h-[520px] flex-col overflow-hidden">
        <div class="space-y-2 border-b p-3">
          <div class="relative">
            <Search class="pointer-events-none absolute left-2.5 top-2.5 h-3.5 w-3.5 text-muted-foreground" />
            <Input v-model="searchKeyword" placeholder="搜索城市 / 省份" class="h-8 pl-8 text-xs" />
          </div>
          <Select v-model="filterRegion" :options="regionOptions" size="sm" class="w-full" />
        </div>

        <div class="flex-1 divide-y overflow-y-auto">
          <button
            v-for="c in filteredCities"
            :key="c.cityId"
            class="flex w-full items-center justify-between gap-2 px-3.5 py-2.5 text-left transition-colors"
            :class="
              c.cityName === selectedCityName
                ? 'bg-primary/10 text-primary'
                : 'hover:bg-muted/40'
            "
            @click="selectCity(c.cityName)"
          >
            <div class="min-w-0">
              <div class="flex items-center gap-1.5">
                <span class="truncate text-sm font-semibold">{{ c.cityName }}</span>
                <span class="truncate text-[11px] text-muted-foreground">{{ c.province }}</span>
              </div>
              <div class="mt-0.5 flex items-center gap-1.5 text-xs text-muted-foreground">
                <Snowflake v-if="c.isSnowing" class="h-3 w-3 shrink-0 text-sky-500" />
                <CloudRain v-else-if="c.isRainy" class="h-3 w-3 shrink-0 text-blue-500" />
                <Sun v-else-if="c.isWarm" class="h-3 w-3 shrink-0 text-amber-500" />
                <CloudSun v-else class="h-3 w-3 shrink-0 text-slate-400" />
                <span class="truncate">{{ c.weatherText }}</span>
              </div>
            </div>

            <div class="shrink-0 text-right font-mono">
              <div class="text-xs font-semibold text-foreground">
                {{ c.tempMin ?? '--' }}° ~ {{ c.tempMax ?? '--' }}°
              </div>
              <div v-if="c.currentTemp != null" class="text-[11px] text-muted-foreground">
                实时 {{ c.currentTemp }}℃
              </div>
            </div>
          </button>

          <div v-if="filteredCities.length === 0" class="px-4 py-10 text-center text-xs text-muted-foreground">
            无匹配城市
          </div>
        </div>
      </Card>

      <!-- Right Pane: Selected City 7-Day Visual Forecast Strip + Historical Records -->
      <div class="min-w-0 space-y-4">
        <Card v-if="selectedCity" class="p-5">
          <div class="flex flex-wrap items-center justify-between gap-4">
            <div class="flex items-center gap-3.5">
              <div class="flex h-12 w-12 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-primary">
                <Snowflake v-if="selectedCity.isSnowing" class="h-6 w-6 text-sky-500" />
                <CloudRain v-else-if="selectedCity.isRainy" class="h-6 w-6 text-blue-500" />
                <Sun v-else-if="selectedCity.isWarm" class="h-6 w-6 text-amber-500" />
                <CloudSun v-else class="h-6 w-6" />
              </div>
              <div>
                <div class="flex items-center gap-2">
                  <h2 class="text-xl font-semibold">{{ selectedCity.cityName }}</h2>
                  <Badge variant="secondary">{{ selectedCity.province }}</Badge>
                  <Badge v-if="selectedCity.region" variant="outline">{{ selectedCity.region }}</Badge>
                </div>
                <div class="mt-1 flex flex-wrap items-center gap-3 text-xs text-muted-foreground">
                  <span>实时状态：<strong class="text-foreground">{{ selectedCity.weatherText }}</strong></span>
                  <span v-if="selectedCity.currentTemp != null">当前约 <strong class="font-mono text-foreground">{{ selectedCity.currentTemp }}℃</strong></span>
                  <span>降水 {{ selectedCity.precipitationMm ?? 0 }}mm · 降雪 {{ selectedCity.snowfallCm ?? 0 }}cm</span>
                </div>
              </div>
            </div>

            <div class="text-right">
              <div class="font-mono text-2xl font-semibold text-foreground">
                {{ selectedCity.tempMin ?? '--' }}° <span class="text-base text-muted-foreground">/</span> {{ selectedCity.tempMax ?? '--' }}°
              </div>
              <div class="mt-0.5 text-[11px] text-muted-foreground">
                数据来源：{{ dictLabel('DATA_SOURCE', selectedCity.source, '气象接口') }} · {{ selectedCity.forecastDate || '--' }}
              </div>
            </div>
          </div>

          <!-- 7-Day Visual Forecast Cards -->
          <div class="mt-5">
            <div class="mb-2.5 flex items-center gap-1.5 text-xs font-medium text-muted-foreground">
              <Calendar class="h-3.5 w-3.5" />
              <span>未来 7 日逐日预报（点击右上角可人工纠偏）</span>
            </div>

            <div v-if="cityForecastRows.length > 0" class="grid gap-2.5 sm:grid-cols-2 md:grid-cols-4 xl:grid-cols-7">
              <div
                v-for="day in cityForecastRows"
                :key="day.id"
                class="relative flex flex-col justify-between rounded-xl border bg-muted/20 p-3 transition-colors hover:bg-muted/40"
              >
                <div class="flex items-center justify-between">
                  <span class="font-mono text-xs font-semibold">{{ formatShortDate(day.forecastDate) }}</span>
                  <button
                    v-if="editingId !== day.id"
                    class="rounded p-1 text-muted-foreground hover:bg-background hover:text-foreground"
                    title="人工纠偏"
                    @click="startEdit(day)"
                  >
                    <Pencil class="h-3 w-3" />
                  </button>
                </div>

                <!-- Inline Edit Mode -->
                <div v-if="editingId === day.id" class="mt-2 space-y-1.5">
                  <Input v-model="editForm.weatherText" placeholder="天气" class="h-7 px-2 text-xs" />
                  <div class="flex items-center gap-1">
                    <Input v-model="editForm.tempMin" type="number" class="h-7 px-1.5 text-xs" />
                    <span class="text-[10px]">~</span>
                    <Input v-model="editForm.tempMax" type="number" class="h-7 px-1.5 text-xs" />
                  </div>
                  <div class="flex items-center gap-1">
                    <Input v-model="editForm.snowfallCm" type="number" placeholder="雪cm" class="h-7 px-1.5 text-xs" />
                  </div>
                  <div class="flex justify-end gap-1 pt-1">
                    <Button size="icon" variant="ghost" class="h-6 w-6 text-emerald-600" @click="saveEdit(day.id)">
                      <Check class="h-3.5 w-3.5" />
                    </Button>
                    <Button size="icon" variant="ghost" class="h-6 w-6" @click="editingId = null">
                      <X class="h-3.5 w-3.5" />
                    </Button>
                  </div>
                </div>

                <!-- Display Mode -->
                <div v-else class="mt-2 space-y-1.5">
                  <div class="flex items-center gap-1.5">
                    <Snowflake v-if="isRowSnow(day)" class="h-4 w-4 text-sky-500" />
                    <CloudRain v-else-if="isRowRain(day)" class="h-4 w-4 text-blue-500" />
                    <Sun v-else-if="(day.tempMax ?? 0) >= 20" class="h-4 w-4 text-amber-500" />
                    <CloudSun v-else class="h-4 w-4 text-slate-500" />
                    <span class="truncate text-xs font-medium">{{ day.weatherText }}</span>
                  </div>
                  <div class="font-mono text-sm font-semibold">
                    {{ day.tempMin ?? '--' }}° ~ {{ day.tempMax ?? '--' }}°
                  </div>
                  <div class="flex items-center gap-1 text-[11px] text-muted-foreground">
                    <Droplets class="h-3 w-3" />
                    <span>{{ day.precipitationMm ?? 0 }}mm</span>
                    <span v-if="(day.snowfallCm ?? 0) > 0" class="text-sky-600">· 雪{{ day.snowfallCm }}cm</span>
                  </div>
                </div>
              </div>
            </div>
            <div v-else class="rounded-lg border border-dashed py-8 text-center text-xs text-muted-foreground">
              {{ loadingCity ? '加载中…' : '该城市暂无未来 7 日预报，点击右上角「立即同步全量天气」拉取' }}
            </div>
          </div>
        </Card>

        <!-- Historical Weather Records for Selected City -->
        <Card class="overflow-hidden">
          <div class="flex items-center justify-between border-b px-4 py-3">
            <div class="flex items-center gap-1.5 text-sm font-medium">
              <History class="h-4 w-4 text-muted-foreground" />
              <span>{{ selectedCityName || '城市' }} · 历史天气归档</span>
            </div>
            <span class="text-xs text-muted-foreground">共 {{ cityHistoryRows.length }} 条</span>
          </div>
          <div class="overflow-x-auto">
            <table class="w-full text-left text-xs">
              <thead class="border-b bg-muted/40 text-muted-foreground">
                <tr class="whitespace-nowrap">
                  <th class="px-4 py-2.5 font-medium">日期</th>
                  <th class="px-4 py-2.5 font-medium">天气现象</th>
                  <th class="px-4 py-2.5 font-medium">低温 ~ 高温</th>
                  <th class="px-4 py-2.5 font-medium">降雨 / 降雪</th>
                  <th class="px-4 py-2.5 font-medium">来源</th>
                </tr>
              </thead>
              <tbody class="divide-y">
                <tr v-for="row in pagedHistory" :key="row.id" class="hover:bg-muted/20">
                  <td class="whitespace-nowrap px-4 py-2 font-mono">{{ row.forecastDate }}</td>
                  <td class="whitespace-nowrap px-4 py-2 font-medium">{{ row.weatherText }}</td>
                  <td class="whitespace-nowrap px-4 py-2 font-mono">{{ row.tempMin ?? '--' }}° ~ {{ row.tempMax ?? '--' }}°</td>
                  <td class="whitespace-nowrap px-4 py-2 font-mono text-muted-foreground">
                    {{ row.precipitationMm ?? 0 }}mm / {{ row.snowfallCm ?? 0 }}cm
                  </td>
                  <td class="whitespace-nowrap px-4 py-2 text-muted-foreground">{{ dictLabel('DATA_SOURCE', row.source, '本地库') }}</td>
                </tr>
                <tr v-if="pagedHistory.length === 0">
                  <td colspan="5" class="px-4 py-6 text-center text-muted-foreground">
                    暂无历史归档记录（每日定时同步后会自动沉淀历史天气）
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <Pagination
            v-if="cityHistoryRows.length > 0"
            :total="cityHistoryRows.length"
            :page="historyPage"
            :page-size="historyPageSize"
            :page-sizes="[10, 20, 50]"
            @update:page="historyPage = $event"
            @update:page-size="historyPageSize = $event"
          />
        </Card>
      </div>
    </div>
  </div>
</template>
