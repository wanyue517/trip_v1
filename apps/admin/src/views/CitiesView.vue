<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import {
  PlusOutlined,
  SearchOutlined,
  ReloadOutlined,
  DeleteOutlined,
  EyeOutlined
} from '@ant-design/icons-vue'
import { adminApi, type CityProfileItem, type AdminCityRealtimeWeather } from '@/lib/api'
import ImageUploadField from '@/components/ImageUploadField.vue'

const REGIONS = ['华北', '东北', '华东', '华中', '华南', '西南', '西北']
const regionOptions = [{ value: '', label: '全部大区' }, ...REGIONS.map((r) => ({ value: r, label: r }))]

const router = useRouter()
const loading = ref(false)
const cities = ref<CityProfileItem[]>([])
const weatherMap = ref<Record<string, AdminCityRealtimeWeather>>({})

const filterRegion = ref('')
const filterProvince = ref('')
const keyword = ref('')
const allProvinces = ref<string[]>([])
const provinceOptions = computed(() => [
  { value: '', label: '全部省份' },
  ...allProvinces.value.map((p) => ({ value: p, label: p }))
])

const showCreate = ref(false)
const saving = ref(false)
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

const filteredCities = computed(() =>
  cities.value.filter((c) => !filterRegion.value || (c.region || '') === filterRegion.value)
)

const columns = [
  {
    title: '城市',
    dataIndex: 'cityName',
    key: 'cityName',
    width: 220,
    sorter: (a: CityProfileItem, b: CityProfileItem) => (a.cityName || '').localeCompare(b.cityName || '', 'zh-CN')
  },
  {
    title: '省份 / 大区',
    key: 'province',
    width: 170,
    sorter: (a: CityProfileItem, b: CityProfileItem) => (a.province || '').localeCompare(b.province || '', 'zh-CN')
  },
  { title: '实时天气', key: 'weather', width: 180 },
  {
    title: '热度',
    dataIndex: 'popularScore',
    key: 'popularScore',
    width: 90,
    sorter: (a: CityProfileItem, b: CityProfileItem) => (a.popularScore ?? 0) - (b.popularScore ?? 0)
  },
  {
    title: '建议天数',
    key: 'days',
    width: 110,
    sorter: (a: CityProfileItem, b: CityProfileItem) => (a.recommendedDaysMin ?? 0) - (b.recommendedDaysMin ?? 0)
  },
  { title: '城市简介', dataIndex: 'intro', key: 'intro', ellipsis: true },
  { title: '操作', key: 'action', width: 140, fixed: 'right' as const }
]

async function load() {
  loading.value = true
  try {
    const [cityList, weatherList] = await Promise.all([
      adminApi.listCities(filterProvince.value.trim() || undefined, keyword.value.trim() || undefined),
      adminApi
        .listRealtimeWeather(keyword.value.trim() || undefined, filterProvince.value.trim() || undefined)
        .catch(() => [] as AdminCityRealtimeWeather[])
    ])
    cities.value = cityList
    if (allProvinces.value.length === 0 && cityList.length > 0) {
      allProvinces.value = Array.from(new Set(cityList.map((c) => c.province).filter(Boolean))).sort((a, b) =>
        a.localeCompare(b, 'zh-CN')
      )
    }
    const map: Record<string, AdminCityRealtimeWeather> = {}
    for (const w of weatherList) map[w.cityName] = w
    weatherMap.value = map
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filterRegion.value = ''
  filterProvince.value = ''
  keyword.value = ''
  load()
}

async function createCity() {
  if (!form.value.cityName.trim() || !form.value.province.trim()) {
    message.warning('请填写城市名称和所属省份')
    return
  }
  saving.value = true
  try {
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
    message.success('新增城市成功')
    showCreate.value = false
    form.value = {
      cityName: '',
      province: '',
      adcode: '',
      latitude: 34.3416,
      longitude: 108.9398,
      popularScore: 85,
      intro: '',
      coverImageUrl: ''
    }
    await load()
  } finally {
    saving.value = false
  }
}

async function remove(id: number | string) {
  await adminApi.deleteCity(id)
  cities.value = cities.value.filter((c) => c.id !== id)
  message.success('已删除城市')
}

onMounted(load)
</script>

<template>
  <div class="space-y-4">
    <!-- Filter Bar -->
    <a-card size="small">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <a-space wrap>
          <a-select
            v-model:value="filterRegion"
            :options="regionOptions"
            style="width: 130px"
            placeholder="大区"
          />
          <a-select
            v-model:value="filterProvince"
            :options="provinceOptions"
            placeholder="全部省份"
            show-search
            allow-clear
            style="width: 150px"
            @change="load"
          />
          <a-input
            v-model:value="keyword"
            placeholder="搜索城市名 / 编码"
            style="width: 210px"
            allow-clear
            @press-enter="load"
          />
          <a-button type="primary" :loading="loading" @click="load">
            <template #icon><SearchOutlined /></template>
            查询
          </a-button>
          <a-button @click="resetFilters">
            <template #icon><ReloadOutlined /></template>
            重置
          </a-button>
        </a-space>

        <a-button type="primary" @click="showCreate = true">
          <template #icon><PlusOutlined /></template>
          新增城市
        </a-button>
      </div>
    </a-card>

    <!-- Data Table -->
    <a-card size="small" :body-style="{ padding: '0' }">
      <a-table
        :columns="columns"
        :data-source="filteredCities"
        :loading="loading"
        :scroll="{ x: 1020 }"
        row-key="id"
        size="middle"
        :pagination="{ pageSize: 20, showSizeChanger: true, showQuickJumper: true, showTotal: (t: number) => `共 ${t} 座城市` }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'cityName'">
            <div class="flex items-center gap-2.5">
              <a-image
                v-if="record.coverImageUrl"
                :src="adminApi.resolveMediaUrl(record.coverImageUrl)"
                :width="56"
                :height="36"
                class="shrink-0 rounded object-cover"
              />
              <div
                v-else
                class="flex h-9 w-14 shrink-0 items-center justify-center rounded border border-dashed border-slate-200 bg-slate-50 text-[10px] text-slate-400"
              >
                无图
              </div>
              <div class="min-w-0">
                <a class="font-medium text-blue-600 hover:underline" @click="router.push(`/cities/${record.id}`)">
                  {{ record.cityName }}
                </a>
                <div v-if="record.adcode" class="font-mono text-[11px] text-slate-400">{{ record.adcode }}</div>
              </div>
            </div>
          </template>

          <template v-else-if="column.key === 'province'">
            <a-space :size="4">
              <a-tag color="blue" class="!m-0">{{ record.province }}</a-tag>
              <a-tag v-if="record.region" class="!m-0">{{ record.region }}</a-tag>
            </a-space>
          </template>

          <template v-else-if="column.key === 'weather'">
            <span v-if="weatherMap[record.cityName]" class="text-xs">
              <a-tag
                :color="weatherMap[record.cityName].isSnowing ? 'cyan' : weatherMap[record.cityName].isRainy ? 'blue' : 'gold'"
                class="!m-0 mr-1.5"
              >
                {{ weatherMap[record.cityName].weatherText }}
              </a-tag>
              <span class="font-mono text-slate-500">
                {{ weatherMap[record.cityName].tempMin ?? '--' }}°~{{ weatherMap[record.cityName].tempMax ?? '--' }}°
              </span>
            </span>
            <span v-else class="text-xs text-slate-400">--</span>
          </template>

          <template v-else-if="column.key === 'popularScore'">
            <span class="font-mono font-medium">{{ record.popularScore }}</span>
          </template>

          <template v-else-if="column.key === 'days'">
            <span>{{ record.recommendedDaysMin }}-{{ record.recommendedDaysMax }} 天</span>
          </template>

          <template v-else-if="column.key === 'action'">
            <a-space :size="0" split>
              <a-button type="link" size="small" @click="router.push(`/cities/${record.id}`)">
                <template #icon><EyeOutlined /></template>
                详情
              </a-button>
              <a-popconfirm title="确认删除该城市？" @confirm="remove(record.id)">
                <a-button type="link" danger size="small">
                  <template #icon><DeleteOutlined /></template>
                  删除
                </a-button>
              </a-popconfirm>
            </a-space>
          </template>
        </template>
      </a-table>
    </a-card>

    <!-- Create City Modal -->
    <a-modal
      v-model:open="showCreate"
      title="新增城市"
      :confirm-loading="saving"
      width="680px"
      @ok="createCity"
    >
      <a-form layout="vertical" class="mt-2">
        <a-row :gutter="16">
          <a-col :span="8">
            <a-form-item label="城市名称" required>
              <a-input v-model:value="form.cityName" placeholder="如：洛阳" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="所属省份" required>
              <a-input v-model:value="form.province" placeholder="如：河南" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="国标 adcode">
              <a-input v-model:value="form.adcode" placeholder="如：410300" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="纬度">
              <a-input-number v-model:value="form.latitude" :step="0.0001" style="width: 100%" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="经度">
              <a-input-number v-model:value="form.longitude" :step="0.0001" style="width: 100%" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="推荐权重">
              <a-input-number v-model:value="form.popularScore" :min="0" :max="100" style="width: 100%" />
            </a-form-item>
          </a-col>
          <a-col :span="24">
            <a-form-item label="城市简介">
              <a-input v-model:value="form.intro" placeholder="一句话亮点" />
            </a-form-item>
          </a-col>
          <a-col :span="24">
            <a-form-item label="城市封面图">
              <ImageUploadField v-model="form.coverImageUrl" />
            </a-form-item>
          </a-col>
        </a-row>
      </a-form>
    </a-modal>
  </div>
</template>
