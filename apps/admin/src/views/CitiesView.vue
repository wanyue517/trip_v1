<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Plus,
  Search,
  RotateCcw,
  ChevronRight,
  Trash2,
  CloudSun,
  Snowflake,
  CloudRain,
  Sun,
  LayoutGrid,
  Table as TableIcon
} from 'lucide-vue-next'
import { adminApi, type CityProfileItem, type AdminCityRealtimeWeather } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import ImageUploadField from '@/components/ImageUploadField.vue'
import Badge from '@/components/ui/Badge.vue'
import Pagination from '@/components/ui/Pagination.vue'

const REGIONS = ['华北', '东北', '华东', '华中', '华南', '西南', '西北']

const router = useRouter()
const cities = ref<CityProfileItem[]>([])
const weatherMap = ref<Record<string, AdminCityRealtimeWeather>>({})

const filterRegion = ref('')
const filterProvince = ref('')
const keyword = ref('')
const viewMode = ref<'table' | 'grid'>('table')
const page = ref(1)
const pageSize = ref(20)

const showCreate = ref(false)
const form = ref({
  cityName: '',
  province: '',
  adcode: '',
  latitude: 34.3416,
  longitude: 108.9398,
  popularScore: 85,
  intro: '',
  coverImageUrl: ''
})

const filteredCities = computed(() => {
  return cities.value.filter((c) => {
    if (filterRegion.value && (c.region || '') !== filterRegion.value) return false
    return true
  })
})

const pagedCities = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return filteredCities.value.slice(start, start + pageSize.value)
})

async function load() {
  page.value = 1
  const [cityList, weatherList] = await Promise.all([
    adminApi.listCities(
      filterProvince.value.trim() || undefined,
      keyword.value.trim() || undefined
    ),
    adminApi.listRealtimeWeather(
      keyword.value.trim() || undefined,
      filterProvince.value.trim() || undefined
    ).catch(() => [] as AdminCityRealtimeWeather[])
  ])
  cities.value = cityList
  const map: Record<string, AdminCityRealtimeWeather> = {}
  for (const w of weatherList) {
    map[w.cityName] = w
  }
  weatherMap.value = map
}

function resetFilters() {
  filterRegion.value = ''
  filterProvince.value = ''
  keyword.value = ''
  load()
}

async function createCity() {
  if (!form.value.cityName.trim() || !form.value.province.trim()) return
  await adminApi.saveCity({
    cityName: form.value.cityName.trim(),
    province: form.value.province.trim(),
    adcode: form.value.adcode.trim() || undefined,
    latitude: Number(form.value.latitude),
    longitude: Number(form.value.longitude),
    popularScore: Number(form.value.popularScore) || 80,
    intro: form.value.intro.trim() || undefined,
    coverImageUrl: form.value.coverImageUrl.trim() || undefined,
    enabled: true
  })
  showCreate.value = false
  form.value.cityName = ''
  form.value.province = ''
  form.value.adcode = ''
  form.value.intro = ''
  form.value.coverImageUrl = ''
  await load()
}

async function remove(id: number | string, e: Event) {
  e.stopPropagation()
  await adminApi.deleteCity(id)
  cities.value = cities.value.filter((c) => c.id !== id)
}

onMounted(load)
</script>

<template>
  <div class="space-y-4">
    <!-- Filter & Toolbar -->
    <Card class="p-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="flex flex-wrap items-center gap-2">
          <select
            v-model="filterRegion"
            class="h-9 rounded-md border border-input bg-background px-3 text-sm"
            @change="page = 1"
          >
            <option value="">全部大区</option>
            <option v-for="r in REGIONS" :key="r" :value="r">{{ r }}</option>
          </select>
          <Input v-model="filterProvince" placeholder="省份 (如 山西)" class="w-36" @keyup.enter="load" />
          <Input v-model="keyword" placeholder="搜索城市名 / 编码" class="w-48" @keyup.enter="load" />
          <Button variant="secondary" @click="load">
            <Search class="h-4 w-4" />
            <span>查询</span>
          </Button>
          <Button variant="ghost" @click="resetFilters">
            <RotateCcw class="h-3.5 w-3.5" />
            <span>重置</span>
          </Button>
        </div>

        <div class="flex items-center gap-2">
          <div class="flex items-center rounded-md border bg-muted/40 p-0.5">
            <Button
              size="icon"
              :variant="viewMode === 'table' ? 'default' : 'ghost'"
              class="h-7 w-7"
              title="表格视图"
              @click="viewMode = 'table'"
            >
              <TableIcon class="h-3.5 w-3.5" />
            </Button>
            <Button
              size="icon"
              :variant="viewMode === 'grid' ? 'default' : 'ghost'"
              class="h-7 w-7"
              title="卡片视图"
              @click="viewMode = 'grid'"
            >
              <LayoutGrid class="h-3.5 w-3.5" />
            </Button>
          </div>
          <Button @click="showCreate = !showCreate">
            <Plus class="h-4 w-4" />
            <span>新增城市</span>
          </Button>
        </div>
      </div>
    </Card>

    <!-- Create Form -->
    <Card v-if="showCreate" class="p-5">
      <div class="grid gap-4 sm:grid-cols-3">
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">城市名称</label>
          <Input v-model="form.cityName" placeholder="如：洛阳" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">所属省份</label>
          <Input v-model="form.province" placeholder="如：河南" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">国标 adcode</label>
          <Input v-model="form.adcode" placeholder="如：410300" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">纬度</label>
          <Input v-model="form.latitude" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">经度</label>
          <Input v-model="form.longitude" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">推荐权重</label>
          <Input v-model="form.popularScore" type="number" />
        </div>
        <div class="space-y-1.5 sm:col-span-3">
          <label class="text-xs font-medium text-muted-foreground">城市简介</label>
          <Input v-model="form.intro" placeholder="一句话亮点" />
        </div>
        <div class="space-y-1.5 sm:col-span-3">
          <label class="text-xs font-medium text-muted-foreground">城市封面图（全业务共享）</label>
          <ImageUploadField v-model="form.coverImageUrl" />
        </div>
      </div>
      <div class="mt-4 flex justify-end gap-2">
        <Button variant="outline" @click="showCreate = false">取消</Button>
        <Button @click="createCity">保存</Button>
      </div>
    </Card>

    <!-- Table View (Default: compact, crisp, scales to 350+ cities) -->
    <Card v-if="viewMode === 'table'" class="overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-sm">
          <thead class="border-b bg-muted/40 text-xs text-muted-foreground">
            <tr class="whitespace-nowrap">
              <th class="px-4 py-3 font-medium">城市</th>
              <th class="px-4 py-3 font-medium">省份 / 大区</th>
              <th class="px-4 py-3 font-medium">实时天气</th>
              <th class="px-4 py-3 font-medium">热度 / 建议天数</th>
              <th class="px-4 py-3 font-medium">简介</th>
              <th class="px-4 py-3 text-right font-medium">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y">
            <tr
              v-for="c in pagedCities"
              :key="c.id"
              class="cursor-pointer transition-colors hover:bg-muted/30"
              @click="router.push(`/cities/${c.id}`)"
            >
              <td class="whitespace-nowrap px-4 py-3">
                <div class="font-medium text-foreground">{{ c.cityName }}</div>
                <div v-if="c.adcode" class="font-mono text-[11px] text-muted-foreground">{{ c.adcode }}</div>
              </td>
              <td class="whitespace-nowrap px-4 py-3">
                <div class="flex items-center gap-1.5">
                  <Badge variant="secondary">{{ c.province }}</Badge>
                  <Badge v-if="c.region" variant="outline">{{ c.region }}</Badge>
                </div>
              </td>
              <td class="whitespace-nowrap px-4 py-3">
                <div v-if="weatherMap[c.cityName]" class="flex items-center gap-2 text-xs">
                  <Snowflake v-if="weatherMap[c.cityName].isSnowing" class="h-3.5 w-3.5 shrink-0 text-sky-500" />
                  <CloudRain v-else-if="weatherMap[c.cityName].isRainy" class="h-3.5 w-3.5 shrink-0 text-blue-500" />
                  <Sun v-else-if="weatherMap[c.cityName].isWarm" class="h-3.5 w-3.5 shrink-0 text-amber-500" />
                  <CloudSun v-else class="h-3.5 w-3.5 shrink-0 text-slate-500" />
                  <span class="font-medium">{{ weatherMap[c.cityName].weatherText }}</span>
                  <span class="font-mono text-muted-foreground">
                    {{ weatherMap[c.cityName].tempMin ?? '--' }}°~{{ weatherMap[c.cityName].tempMax ?? '--' }}°
                  </span>
                </div>
                <span v-else class="text-xs text-muted-foreground">--</span>
              </td>
              <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">
                <span class="font-mono font-medium text-foreground">{{ c.popularScore }}</span>
                <span class="mx-1.5">·</span>
                <span>{{ c.recommendedDaysMin }}-{{ c.recommendedDaysMax }}天</span>
              </td>
              <td class="max-w-xs px-4 py-3 text-xs text-muted-foreground">
                <div class="truncate">{{ c.intro || '-' }}</div>
              </td>
              <td class="whitespace-nowrap px-4 py-3 text-right">
                <div class="inline-flex items-center gap-1">
                  <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" @click="remove(c.id, $event)">
                    <Trash2 class="h-3.5 w-3.5" />
                  </Button>
                  <ChevronRight class="h-4 w-4 text-muted-foreground" />
                </div>
              </td>
            </tr>
            <tr v-if="pagedCities.length === 0">
              <td colspan="6" class="px-4 py-10 text-center text-sm text-muted-foreground">暂无匹配的城市数据</td>
            </tr>
          </tbody>
        </table>
      </div>
      <Pagination
        :total="filteredCities.length"
        :page="page"
        :page-size="pageSize"
        @update:page="page = $event"
        @update:page-size="pageSize = $event"
      />
    </Card>

    <!-- Grid View -->
    <div v-else class="space-y-4">
      <div class="grid gap-3 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
        <Card
          v-for="c in pagedCities"
          :key="c.id"
          class="cursor-pointer p-4 transition-all hover:border-primary/50 hover:shadow-md"
          @click="router.push(`/cities/${c.id}`)"
        >
          <div class="flex items-start justify-between gap-2">
            <div class="min-w-0">
              <div class="flex flex-wrap items-center gap-1.5">
                <span class="text-base font-semibold">{{ c.cityName }}</span>
                <Badge variant="secondary">{{ c.province }}</Badge>
                <Badge v-if="c.region" variant="outline">{{ c.region }}</Badge>
              </div>
              <p v-if="c.intro" class="mt-1.5 line-clamp-2 text-xs text-muted-foreground">{{ c.intro }}</p>
            </div>
            <ChevronRight class="h-4 w-4 shrink-0 text-muted-foreground" />
          </div>
          <div
            v-if="weatherMap[c.cityName]"
            class="mt-3 flex items-center justify-between rounded-md bg-muted/50 px-2.5 py-1.5 text-xs"
          >
            <div class="flex items-center gap-1.5 font-medium">
              <Snowflake v-if="weatherMap[c.cityName].isSnowing" class="h-3.5 w-3.5 text-sky-500" />
              <CloudRain v-else-if="weatherMap[c.cityName].isRainy" class="h-3.5 w-3.5 text-blue-500" />
              <Sun v-else-if="weatherMap[c.cityName].isWarm" class="h-3.5 w-3.5 text-amber-500" />
              <CloudSun v-else class="h-3.5 w-3.5 text-slate-500" />
              <span>{{ weatherMap[c.cityName].weatherText }}</span>
            </div>
            <span class="font-mono text-muted-foreground">
              {{ weatherMap[c.cityName].tempMin ?? '--' }}°~{{ weatherMap[c.cityName].tempMax ?? '--' }}°
            </span>
          </div>
          <div class="mt-2.5 flex items-center justify-between text-xs text-muted-foreground">
            <span>热度 {{ c.popularScore }}</span>
            <span>建议 {{ c.recommendedDaysMin }}-{{ c.recommendedDaysMax }} 天</span>
          </div>
        </Card>
      </div>
      <Card class="overflow-hidden">
        <Pagination
          :total="filteredCities.length"
          :page="page"
          :page-size="pageSize"
          @update:page="page = $event"
          @update:page-size="pageSize = $event"
        />
      </Card>
    </div>
  </div>
</template>
