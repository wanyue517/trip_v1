<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Plus, Search, ChevronRight, Trash2, CloudSun, Snowflake, CloudRain, Sun } from 'lucide-vue-next'
import { adminApi, type CityProfileItem, type AdminCityRealtimeWeather } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import ImageUploadField from '@/components/ImageUploadField.vue'
import Badge from '@/components/ui/Badge.vue'

const router = useRouter()
const cities = ref<CityProfileItem[]>([])
const weatherMap = ref<Record<string, AdminCityRealtimeWeather>>({})
const filterProvince = ref('')
const keyword = ref('')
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

async function load() {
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
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">城市中心</h1>
      <Button @click="showCreate = !showCreate">
        <Plus class="h-4 w-4" />
        <span>新增城市</span>
      </Button>
    </div>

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

    <div class="flex flex-wrap items-center gap-2">
      <Input v-model="filterProvince" placeholder="按省份筛选 (如 山西)" class="w-44" />
      <Input v-model="keyword" placeholder="搜索城市名 / 编码" class="w-52" />
      <Button variant="secondary" @click="load">
        <Search class="h-4 w-4" />
        <span>查询</span>
      </Button>
    </div>

    <div class="grid gap-3 md:grid-cols-2 lg:grid-cols-3">
      <Card
        v-for="c in cities"
        :key="c.id"
        class="cursor-pointer p-4 transition-all hover:border-primary/50 hover:shadow-md"
        @click="router.push(`/cities/${c.id}`)"
      >
        <div class="flex items-start justify-between">
          <div>
            <div class="flex items-center gap-2">
              <span class="text-base font-semibold">{{ c.cityName }}</span>
              <Badge variant="secondary">{{ c.province }}</Badge>
              <Badge v-if="c.adcode" variant="outline" class="font-mono text-[11px]">{{ c.adcode }}</Badge>
            </div>
            <p v-if="c.intro" class="mt-1.5 line-clamp-2 text-xs text-muted-foreground">{{ c.intro }}</p>
          </div>
          <div class="flex items-center gap-1">
            <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" @click="remove(c.id, $event)">
              <Trash2 class="h-3.5 w-3.5" />
            </Button>
            <ChevronRight class="h-4 w-4 text-muted-foreground" />
          </div>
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
            {{ weatherMap[c.cityName].tempMin ?? '--' }}° ~ {{ weatherMap[c.cityName].tempMax ?? '--' }}°
          </span>
        </div>
        <div class="mt-3 flex items-center justify-between text-xs text-muted-foreground">
          <span>热度 {{ c.popularScore }}</span>
          <span>建议 {{ c.recommendedDaysMin }}-{{ c.recommendedDaysMax }} 天</span>
        </div>
      </Card>
    </div>
  </div>
</template>
