<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { CloudSun, Snowflake, CloudRain, Sun, RefreshCw, Search, Pencil, Check, X, History, Radio } from 'lucide-vue-next'
import { adminApi, type AdminCityRealtimeWeather, type AdminWeatherDailyRecord } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'

const activeTab = ref<'realtime' | 'history'>('realtime')
const realtimeList = ref<AdminCityRealtimeWeather[]>([])
const historyList = ref<AdminWeatherDailyRecord[]>([])

const realtimeKeyword = ref('')
const realtimeProvince = ref('')
const historyCity = ref('')
const historyScope = ref<'ALL' | 'FORECAST' | 'HISTORY'>('ALL')

const loading = ref(false)
const syncing = ref(false)
const syncBanner = ref('')

const editingId = ref<string | null>(null)
const editForm = ref({
  weatherText: '',
  tempMin: 0,
  tempMax: 0,
  precipitationMm: 0,
  snowfallCm: 0
})

const snowCitiesCount = computed(() => realtimeList.value.filter((c) => c.isSnowing).length)
const warmCitiesCount = computed(() => realtimeList.value.filter((c) => c.isWarm).length)
const rainyCitiesCount = computed(() => realtimeList.value.filter((c) => c.isRainy).length)

async function loadRealtime() {
  loading.value = true
  try {
    realtimeList.value = await adminApi.listRealtimeWeather(
      realtimeKeyword.value.trim() || undefined,
      realtimeProvince.value.trim() || undefined
    )
  } finally {
    loading.value = false
  }
}

async function loadHistory() {
  loading.value = true
  try {
    historyList.value = await adminApi.listWeatherHistory({
      cityName: historyCity.value.trim() || undefined,
      scope: historyScope.value,
      limit: 300
    })
  } finally {
    loading.value = false
  }
}

async function triggerSync() {
  syncing.value = true
  syncBanner.value = ''
  try {
    const res = await adminApi.refreshAllWeather()
    syncBanner.value = `已同步 ${res.updatedCities} 个城市的最新 7 日天气并更新动态标签`
    await Promise.all([loadRealtime(), loadHistory()])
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

function cancelEdit() {
  editingId.value = null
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
  await Promise.all([loadHistory(), loadRealtime()])
}

function formatTemp(min?: number | null, max?: number | null) {
  if (min == null && max == null) return '--'
  return `${min ?? '--'}° ~ ${max ?? '--'}°`
}

onMounted(async () => {
  await Promise.all([loadRealtime(), loadHistory()])
})
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="flex items-center gap-2.5">
        <CloudSun class="h-6 w-6 text-primary" />
        <h1 class="text-2xl font-semibold tracking-tight">天气中心</h1>
      </div>
      <Button :disabled="syncing" @click="triggerSync">
        <RefreshCw class="h-4 w-4" :class="{ 'animate-spin': syncing }" />
        <span>{{ syncing ? '同步中…' : '立即同步全量天气' }}</span>
      </Button>
    </div>

    <div
      v-if="syncBanner"
      class="rounded-lg bg-primary/10 px-4 py-2.5 text-sm font-medium text-primary"
    >
      {{ syncBanner }}
    </div>

    <!-- KPI Summary -->
    <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
      <Card class="p-4">
        <div class="text-xs text-muted-foreground">已覆盖城市</div>
        <div class="mt-1 text-2xl font-semibold">{{ realtimeList.length }}</div>
      </Card>
      <Card class="p-4">
        <div class="flex items-center gap-1.5 text-xs text-muted-foreground">
          <Snowflake class="h-3.5 w-3.5 text-sky-500" />
          <span>降雪城市</span>
        </div>
        <div class="mt-1 text-2xl font-semibold text-sky-600">{{ snowCitiesCount }}</div>
      </Card>
      <Card class="p-4">
        <div class="flex items-center gap-1.5 text-xs text-muted-foreground">
          <CloudRain class="h-3.5 w-3.5 text-blue-500" />
          <span>降雨城市</span>
        </div>
        <div class="mt-1 text-2xl font-semibold text-blue-600">{{ rainyCitiesCount }}</div>
      </Card>
      <Card class="p-4">
        <div class="flex items-center gap-1.5 text-xs text-muted-foreground">
          <Sun class="h-3.5 w-3.5 text-amber-500" />
          <span>暖冬城市 (≥20℃)</span>
        </div>
        <div class="mt-1 text-2xl font-semibold text-amber-600">{{ warmCitiesCount }}</div>
      </Card>
    </div>

    <!-- Mode Switch Tabs -->
    <div class="flex items-center gap-2 border-b pb-3">
      <Button
        :variant="activeTab === 'realtime' ? 'default' : 'outline'"
        @click="activeTab = 'realtime'"
      >
        <Radio class="h-4 w-4" />
        <span>所有城市实时天气</span>
      </Button>
      <Button
        :variant="activeTab === 'history' ? 'default' : 'outline'"
        @click="activeTab = 'history'"
      >
        <History class="h-4 w-4" />
        <span>历史与 7 日天气预报</span>
      </Button>
    </div>

    <!-- Tab 1: All Cities Realtime Weather -->
    <div v-if="activeTab === 'realtime'" class="space-y-4">
      <div class="flex flex-wrap items-center gap-2">
        <Input v-model="realtimeProvince" placeholder="按省份筛选 (如 四川)" class="w-44" @keyup.enter="loadRealtime" />
        <Input v-model="realtimeKeyword" placeholder="搜索城市名" class="w-52" @keyup.enter="loadRealtime" />
        <Button variant="secondary" @click="loadRealtime">
          <Search class="h-4 w-4" />
          <span>查询</span>
        </Button>
      </div>

      <Card class="overflow-hidden">
        <div class="overflow-x-auto">
          <table class="w-full text-left text-sm">
            <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
              <tr>
                <th class="px-4 py-3 font-medium">城市</th>
                <th class="px-4 py-3 font-medium">实时 / 今日天气</th>
                <th class="px-4 py-3 font-medium">温度区间</th>
                <th class="px-4 py-3 font-medium">降水 / 降雪</th>
                <th class="px-4 py-3 font-medium">状态标签</th>
                <th class="px-4 py-3 font-medium">数据日期 / 来源</th>
              </tr>
            </thead>
            <tbody class="divide-y">
              <tr v-for="c in realtimeList" :key="c.cityId" class="hover:bg-muted/30">
                <td class="px-4 py-3">
                  <div class="font-medium">{{ c.cityName }}</div>
                  <div class="text-xs text-muted-foreground">{{ c.province }} · {{ c.region || '国内' }}</div>
                </td>
                <td class="px-4 py-3">
                  <div class="flex items-center gap-2">
                    <Snowflake v-if="c.isSnowing" class="h-4 w-4 text-sky-500" />
                    <CloudRain v-else-if="c.isRainy" class="h-4 w-4 text-blue-500" />
                    <Sun v-else-if="c.isWarm" class="h-4 w-4 text-amber-500" />
                    <CloudSun v-else class="h-4 w-4 text-slate-500" />
                    <span class="font-medium">{{ c.weatherText }}</span>
                    <span v-if="c.currentTemp != null" class="font-mono text-xs text-primary">{{ c.currentTemp }}℃</span>
                  </div>
                </td>
                <td class="px-4 py-3 font-mono text-xs">{{ formatTemp(c.tempMin, c.tempMax) }}</td>
                <td class="px-4 py-3 font-mono text-xs text-muted-foreground">
                  雨 {{ c.precipitationMm ?? 0 }}mm / 雪 {{ c.snowfallCm ?? 0 }}cm
                </td>
                <td class="px-4 py-3">
                  <div class="flex flex-wrap gap-1">
                    <Badge v-if="c.isSnowing" variant="secondary" class="bg-sky-100 text-sky-700">降雪</Badge>
                    <Badge v-if="c.isRainy" variant="secondary" class="bg-blue-100 text-blue-700">降雨</Badge>
                    <Badge v-if="c.isWarm" variant="secondary" class="bg-amber-100 text-amber-700">暖冬</Badge>
                    <span v-if="!c.isSnowing && !c.isRainy && !c.isWarm" class="text-xs text-muted-foreground">常规</span>
                  </div>
                </td>
                <td class="px-4 py-3 text-xs text-muted-foreground">
                  <div>{{ c.forecastDate || '--' }}</div>
                  <div class="font-mono text-[11px]">{{ c.source }}</div>
                </td>
              </tr>
              <tr v-if="!loading && realtimeList.length === 0">
                <td colspan="6" class="px-4 py-8 text-center text-muted-foreground">暂无城市天气数据</td>
              </tr>
            </tbody>
          </table>
        </div>
      </Card>
    </div>

    <!-- Tab 2: Historical & 7-Day Forecast Records -->
    <div v-else class="space-y-4">
      <div class="flex flex-wrap items-center gap-2">
        <Input v-model="historyCity" placeholder="按城市筛选 (如 哈尔滨)" class="w-48" @keyup.enter="loadHistory" />
        <div class="flex items-center gap-1 rounded-lg border bg-card p-1">
          <Button
            size="sm"
            :variant="historyScope === 'ALL' ? 'default' : 'ghost'"
            @click="historyScope = 'ALL'; loadHistory()"
          >
            全部
          </Button>
          <Button
            size="sm"
            :variant="historyScope === 'FORECAST' ? 'default' : 'ghost'"
            @click="historyScope = 'FORECAST'; loadHistory()"
          >
            未来 7 日预报
          </Button>
          <Button
            size="sm"
            :variant="historyScope === 'HISTORY' ? 'default' : 'ghost'"
            @click="historyScope = 'HISTORY'; loadHistory()"
          >
            历史记录
          </Button>
        </div>
        <Button variant="secondary" @click="loadHistory">
          <Search class="h-4 w-4" />
          <span>查询</span>
        </Button>
      </div>

      <Card class="overflow-hidden">
        <div class="overflow-x-auto">
          <table class="w-full text-left text-sm">
            <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
              <tr>
                <th class="px-4 py-3 font-medium">日期</th>
                <th class="px-4 py-3 font-medium">城市</th>
                <th class="px-4 py-3 font-medium">天气现象</th>
                <th class="px-4 py-3 font-medium">最低 / 最高温 (℃)</th>
                <th class="px-4 py-3 font-medium">降雨(mm) / 降雪(cm)</th>
                <th class="px-4 py-3 font-medium">来源</th>
                <th class="px-4 py-3 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y">
              <tr v-for="row in historyList" :key="row.id" class="hover:bg-muted/30">
                <td class="px-4 py-2.5 font-mono text-xs">
                  <div class="flex items-center gap-1.5">
                    <span>{{ row.forecastDate }}</span>
                    <Badge :variant="row.isHistory ? 'outline' : 'secondary'" class="text-[10px]">
                      {{ row.isHistory ? '历史' : '预报' }}
                    </Badge>
                  </div>
                </td>
                <td class="px-4 py-2.5">
                  <span class="font-medium">{{ row.cityName }}</span>
                  <span class="ml-1.5 text-xs text-muted-foreground">{{ row.province }}</span>
                </td>
                <td class="px-4 py-2.5">
                  <Input v-if="editingId === row.id" v-model="editForm.weatherText" class="h-8 w-28" />
                  <span v-else>{{ row.weatherText }}</span>
                </td>
                <td class="px-4 py-2.5 font-mono text-xs">
                  <div v-if="editingId === row.id" class="flex items-center gap-1">
                    <Input v-model="editForm.tempMin" type="number" class="h-8 w-16" />
                    <span>~</span>
                    <Input v-model="editForm.tempMax" type="number" class="h-8 w-16" />
                  </div>
                  <span v-else>{{ formatTemp(row.tempMin, row.tempMax) }}</span>
                </td>
                <td class="px-4 py-2.5 font-mono text-xs">
                  <div v-if="editingId === row.id" class="flex items-center gap-1">
                    <Input v-model="editForm.precipitationMm" type="number" class="h-8 w-16" />
                    <span>/</span>
                    <Input v-model="editForm.snowfallCm" type="number" class="h-8 w-16" />
                  </div>
                  <span v-else>{{ row.precipitationMm ?? 0 }} / {{ row.snowfallCm ?? 0 }}</span>
                </td>
                <td class="px-4 py-2.5 font-mono text-[11px] text-muted-foreground">
                  {{ row.source || 'DB' }}
                </td>
                <td class="px-4 py-2.5 text-right">
                  <div v-if="editingId === row.id" class="flex justify-end gap-1">
                    <Button size="icon" variant="ghost" class="h-7 w-7 text-emerald-600" @click="saveEdit(row.id)">
                      <Check class="h-4 w-4" />
                    </Button>
                    <Button size="icon" variant="ghost" class="h-7 w-7 text-muted-foreground" @click="cancelEdit">
                      <X class="h-4 w-4" />
                    </Button>
                  </div>
                  <Button v-else size="icon" variant="ghost" class="h-7 w-7" @click="startEdit(row)">
                    <Pencil class="h-3.5 w-3.5" />
                  </Button>
                </td>
              </tr>
              <tr v-if="!loading && historyList.length === 0">
                <td colspan="7" class="px-4 py-8 text-center text-muted-foreground">暂无匹配的天气记录</td>
              </tr>
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  </div>
</template>
