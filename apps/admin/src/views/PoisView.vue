<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  Plus,
  Upload,
  Download,
  Lock,
  RotateCcw,
  CheckCircle2,
  AlertTriangle,
  Save,
  Tags
} from 'lucide-vue-next'
import {
  adminApi,
  type AdminPoiItem,
  type AdminTagItem,
  type CityProfileItem,
  type PoiImportBatch,
  type PoiImportPreview
} from '@/lib/api'
import { dictLabel } from '@/lib/dict'
import Button from '@/components/ui/Button.vue'
import Card from '@/components/ui/Card.vue'
import Input from '@/components/ui/Input.vue'
import ImageUploadField from '@/components/ImageUploadField.vue'
import Badge from '@/components/ui/Badge.vue'
import Switch from '@/components/ui/Switch.vue'
import Select from '@/components/ui/Select.vue'
import Checkbox from '@/components/ui/Checkbox.vue'
import PoiDetailDrawer, { type AnyPoiRecord } from '@/components/PoiDetailDrawer.vue'
import Pagination from '@/components/ui/Pagination.vue'
import Tabs from '@/components/ui/Tabs.vue'

const POI_TYPES = [
  { code: 'SCENIC', label: '核心景区' },
  { code: 'CULTURE', label: '文博展馆' },
  { code: 'LANDMARK', label: '城市地标' },
  { code: 'PARK', label: '公园绿地' },
  { code: 'DISTRICT', label: '街区古镇' },
  { code: 'EXPERIENCE', label: '互动体验' },
  { code: 'FOOD_LANDMARK', label: '网红餐饮打卡' },
  { code: 'ANCHOR', label: '住宿与交通锚点' }
]

const TIME_SLOTS = [
  { code: 'ANY', label: '不限' },
  { code: 'MORNING', label: '上午' },
  { code: 'LUNCH', label: '午间饭点' },
  { code: 'AFTERNOON', label: '下午' },
  { code: 'EVENING', label: '傍晚日落' },
  { code: 'DINNER', label: '晚间饭点' },
  { code: 'NIGHT', label: '夜间' }
]

const WEEKDAYS = [
  { num: 1, label: '周一' },
  { num: 2, label: '周二' },
  { num: 3, label: '周三' },
  { num: 4, label: '周四' },
  { num: 5, label: '周五' },
  { num: 6, label: '周六' },
  { num: 7, label: '周日' }
]

const LOCKABLE_FIELDS = [
  { code: 'poiType', label: '主分类' },
  { code: 'bestTimeSlot', label: '最佳时段' },
  { code: 'ticketInfo', label: '门票' },
  { code: 'openHoursStatus', label: '营业时间' },
  { code: 'closedRules', label: '闭馆规则' },
  { code: 'enabled', label: '启停状态' }
]

const pois = ref<AdminPoiItem[]>([])
const cities = ref<CityProfileItem[]>([])
const poiTags = ref<AdminTagItem[]>([])
const loading = ref(false)
const error = ref('')

// Filters
const filterProvince = ref('')
const filterCityId = ref('')
const filterPoiType = ref('')
const filterPolarity = ref('')
const keyword = ref('')
const page = ref(1)
const pageSize = ref(20)
const poiSortBy = ref('DEFAULT')
const poiSortOptions = [
  { value: 'DEFAULT', label: '默认最近更新' },
  { value: 'SCORE_DESC', label: '按评分从高到低' },
  { value: 'TITLE_ASC', label: '按景点拼音 A→Z' },
  { value: 'CITY_ASC', label: '按城市拼音 A→Z' },
  { value: 'DURATION_DESC', label: '按游玩时长从长到短' }
]
const cityProvinceById = computed(() => {
  const m: Record<string, string> = {}
  for (const c of cities.value) m[String(c.id)] = c.province || ''
  return m
})
const cityProvinceByName = computed(() => {
  const m: Record<string, string> = {}
  for (const c of cities.value) m[c.cityName] = c.province || ''
  return m
})
const sortedPois = computed(() => {
  let list = pois.value
  if (filterProvince.value) {
    list = list.filter((p) => {
      const prov =
        (p.cityId != null ? cityProvinceById.value[String(p.cityId)] : '') ||
        cityProvinceByName.value[p.cityName || ''] ||
        ''
      return prov === filterProvince.value
    })
  }
  if (poiSortBy.value === 'DEFAULT') return list
  return [...list].sort((a, b) => {
    switch (poiSortBy.value) {
      case 'SCORE_DESC':
        return (b.baseScore ?? 0) - (a.baseScore ?? 0)
      case 'TITLE_ASC':
        return (a.title || '').localeCompare(b.title || '', 'zh-CN')
      case 'CITY_ASC':
        return (a.cityName || '').localeCompare(b.cityName || '', 'zh-CN')
      case 'DURATION_DESC':
        return (b.durationMin ?? 0) - (a.durationMin ?? 0)
      default:
        return 0
    }
  })
})
const pagedPois = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return sortedPois.value.slice(start, start + pageSize.value)
})
function resetPoiFilters() {
  filterProvince.value = ''
  filterCityId.value = ''
  filterPoiType.value = ''
  filterPolarity.value = ''
  keyword.value = ''
  page.value = 1
  loadPois()
}
function onProvinceChange() {
  if (filterCityId.value && filterProvince.value) {
    if (cityProvinceById.value[filterCityId.value] !== filterProvince.value) {
      filterCityId.value = ''
    }
  }
  page.value = 1
  loadPois()
}

// Selection & Batch tagging
const selectedIds = ref<string[]>([])
const batchTagCode = ref('')
const batchLock = ref(true)
const batchValidUntil = ref('')

// Editor Modal
const showEditor = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)

interface PoiTagDraft {
  tagId: string
  tagCode: string
  tagName: string
  polarity: string
  validFrom: string
  validUntil: string
  lockedByAdmin: boolean
  note: string
}

const form = ref({
  cityId: '',
  title: '',
  externalId: '',
  poiType: 'SCENIC',
  bestTimeSlot: 'ANY',
  baseScore: 60,
  durationMin: 120,
  ticketInfo: '',
  openHoursStatus: '',
  summary: '',
  imageUrl: '',
  latitude: '' as string | number,
  longitude: '' as string | number,
  recommended: false,
  enabled: true,
  closedWeekdays: [] as number[],
  closedMonths: [] as number[],
  excludeHolidays: true,
  lockedFields: [] as string[],
  tags: [] as PoiTagDraft[]
})

// Import Modal
const showImport = ref(false)
const importTab = ref<'upload' | 'json' | 'batches'>('upload')
const mergeMode = ref<'PATCH' | 'SYNC'>('PATCH')
const selectedFile = ref<File | null>(null)
const rawJson = ref('')
const previewData = ref<PoiImportPreview | null>(null)
const importBusy = ref(false)
const batches = ref<PoiImportBatch[]>([])

const groupedTagDict = computed(() => {
  const groups: Record<string, AdminTagItem[]> = {
    POSITIVE: [],
    NEUTRAL: [],
    NEGATIVE_SOFT: [],
    HARD_BLOCK: []
  }
  for (const t of poiTags.value) {
    const key = groups[t.polarity] ? t.polarity : 'POSITIVE'
    groups[key].push(t)
  }
  return groups
})

const poiTypeLabel = (code: string) => POI_TYPES.find((t) => t.code === code)?.label || code

async function loadMeta() {
  const [cList, tList] = await Promise.all([adminApi.listCities(), adminApi.listTags({ scope: 'POI' })])
  cities.value = cList
  poiTags.value = tList
}

async function loadPois() {
  loading.value = true
  error.value = ''
  try {
    pois.value = await adminApi.listPois({
      cityId: filterCityId.value || undefined,
      poiType: filterPoiType.value || undefined,
      polarity: filterPolarity.value || undefined,
      keyword: keyword.value || undefined
    })
    selectedIds.value = []
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '加载景点失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  form.value = {
    cityId: filterCityId.value || (cities.value[0] ? String(cities.value[0].id) : ''),
    title: '',
    externalId: '',
    poiType: 'SCENIC',
    bestTimeSlot: 'ANY',
    baseScore: 65,
    durationMin: 120,
    ticketInfo: '',
    openHoursStatus: '',
    summary: '',
    imageUrl: '',
    latitude: '',
    longitude: '',
    recommended: false,
    enabled: true,
    closedWeekdays: [],
    closedMonths: [],
    excludeHolidays: true,
    lockedFields: [],
    tags: []
  }
  showEditor.value = true
}

function openEdit(item: AdminPoiItem) {
  editingId.value = item.id
  form.value = {
    cityId: item.cityId || '',
    title: item.title,
    externalId: item.externalId || '',
    poiType: item.poiType || 'SCENIC',
    bestTimeSlot: item.bestTimeSlot || 'ANY',
    baseScore: item.baseScore ?? 60,
    durationMin: item.durationMin ?? 120,
    ticketInfo: item.ticketInfo || '',
    openHoursStatus: item.openHoursStatus || '',
    summary: item.summary || '',
    imageUrl: item.imageUrl || '',
    latitude: item.latitude ?? '',
    longitude: item.longitude ?? '',
    recommended: item.recommended,
    enabled: item.enabled,
    closedWeekdays: [...(item.closedRules?.weekdays || [])],
    closedMonths: [...(item.closedRules?.months || [])],
    excludeHolidays: item.closedRules?.excludeHolidays ?? true,
    lockedFields: [...(item.lockedFields || [])],
    tags: (item.tags || []).map((t) => ({
      tagId: t.tagId,
      tagCode: t.tagCode,
      tagName: t.tagName,
      polarity: t.polarity,
      validFrom: t.validFrom || '',
      validUntil: t.validUntil || '',
      lockedByAdmin: t.lockedByAdmin,
      note: t.note || ''
    }))
  }
  showEditor.value = true
}

function toggleTagOnPoi(tag: AdminTagItem) {
  const idx = form.value.tags.findIndex((t) => t.tagCode === tag.tagCode)
  if (idx >= 0) {
    form.value.tags.splice(idx, 1)
  } else {
    form.value.tags.push({
      tagId: tag.id,
      tagCode: tag.tagCode,
      tagName: tag.tagName,
      polarity: tag.polarity,
      validFrom: '',
      validUntil: '',
      lockedByAdmin: true,
      note: ''
    })
  }
}

function toggleNum(arr: number[], n: number) {
  const idx = arr.indexOf(n)
  if (idx >= 0) arr.splice(idx, 1)
  else arr.push(n)
}

function toggleStr(arr: string[], s: string) {
  const idx = arr.indexOf(s)
  if (idx >= 0) arr.splice(idx, 1)
  else arr.push(s)
}

async function savePoi() {
  saving.value = true
  error.value = ''
  try {
    const hasClosed = form.value.closedWeekdays.length > 0 || form.value.closedMonths.length > 0
    const payload = {
      cityId: form.value.cityId ? Number(form.value.cityId) : null,
      title: form.value.title.trim(),
      externalId: form.value.externalId.trim() || null,
      poiType: form.value.poiType,
      bestTimeSlot: form.value.bestTimeSlot,
      baseScore: Number(form.value.baseScore) || 60,
      durationMin: Number(form.value.durationMin) || 120,
      ticketInfo: form.value.ticketInfo.trim() || null,
      openHoursStatus: form.value.openHoursStatus.trim() || null,
      summary: form.value.summary.trim() || null,
      imageUrl: form.value.imageUrl.trim() || null,
      latitude: form.value.latitude === '' ? null : Number(form.value.latitude),
      longitude: form.value.longitude === '' ? null : Number(form.value.longitude),
      recommended: form.value.recommended,
      enabled: form.value.enabled,
      closedRules: hasClosed
        ? {
            weekdays: form.value.closedWeekdays,
            months: form.value.closedMonths,
            excludeHolidays: form.value.excludeHolidays
          }
        : null,
      lockedFields: form.value.lockedFields,
      tags: form.value.tags.map((t) => ({
        tagId: Number(t.tagId),
        tagCode: t.tagCode,
        validFrom: t.validFrom || null,
        validUntil: t.validUntil || null,
        lockedByAdmin: t.lockedByAdmin,
        note: t.note || null
      }))
    }
    if (editingId.value) {
      await adminApi.updatePoi(editingId.value, payload)
    } else {
      await adminApi.createPoi(payload)
    }
    showEditor.value = false
    await loadPois()
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

async function deletePoi(item: AdminPoiItem) {
  if (!confirm(`确认删除景点「${item.title}」？`)) return
  await adminApi.deletePoi(item.id)
  await loadPois()
}

async function applyBatchTag(mode: 'add' | 'remove') {
  if (!selectedIds.value.length || !batchTagCode.value) return
  await adminApi.batchUpdatePoiTags({
    poiIds: selectedIds.value.map(Number),
    addTagCodes: mode === 'add' ? [batchTagCode.value] : undefined,
    removeTagCodes: mode === 'remove' ? [batchTagCode.value] : undefined,
    lockByAdmin: batchLock.value,
    validUntil: batchValidUntil.value || undefined
  })
  await loadPois()
}

async function onQuickTrendChange(item: AdminPoiItem, tier: string) {
  try {
    const updated = await adminApi.setPoiTrendTier(item.id, { trendTier: tier })
    const idx = pois.value.findIndex((p) => p.id === item.id)
    if (idx >= 0) pois.value[idx] = updated
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '更新热度档位失败'
  }
}

// Import Logic
async function openImport() {
  previewData.value = null
  selectedFile.value = null
  showImport.value = true
  batches.value = await adminApi.listImportBatches()
}

function onFileSelected(ev: Event) {
  const input = ev.target as HTMLInputElement
  selectedFile.value = input.files?.[0] || null
  previewData.value = null
}

async function runPreview() {
  importBusy.value = true
  error.value = ''
  try {
    if (importTab.value === 'upload') {
      if (!selectedFile.value) return
      previewData.value = await adminApi.previewPoiFile(selectedFile.value, mergeMode.value)
    } else {
      if (!rawJson.value.trim()) return
      previewData.value = await adminApi.previewPoiJson(rawJson.value, mergeMode.value)
    }
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '预检失败'
  } finally {
    importBusy.value = false
  }
}

async function runCommit() {
  importBusy.value = true
  error.value = ''
  try {
    if (importTab.value === 'upload') {
      if (!selectedFile.value) return
      await adminApi.commitPoiFile(selectedFile.value, mergeMode.value)
    } else {
      await adminApi.commitPoiJson(rawJson.value, mergeMode.value)
    }
    previewData.value = null
    batches.value = await adminApi.listImportBatches()
    importTab.value = 'batches'
    await loadPois()
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '导入提交失败'
  } finally {
    importBusy.value = false
  }
}

async function rollbackBatch(b: PoiImportBatch) {
  if (!confirm(`确认回滚批次 ${b.batchNo}？`)) return
  await adminApi.rollbackImportBatch(b.id)
  batches.value = await adminApi.listImportBatches()
  await loadPois()
}

function tagChipClass(polarity: string) {
  if (polarity === 'HARD_BLOCK') return 'bg-rose-600 text-white'
  if (polarity === 'NEGATIVE_SOFT') return 'bg-rose-100 text-rose-700'
  if (polarity === 'NEUTRAL') return 'bg-slate-100 text-slate-700'
  return 'bg-emerald-100 text-emerald-700'
}

const route = useRoute()
const detailPoi = ref<AnyPoiRecord | null>(null)
const detailOpen = ref(false)

function openDetail(p: AdminPoiItem) {
  detailPoi.value = p
  detailOpen.value = true
}

function editFromDrawer(p: AnyPoiRecord) {
  detailOpen.value = false
  if ('id' in p) openEdit(p as AdminPoiItem)
}

async function toggleEnabledFromDrawer(p: AnyPoiRecord) {
  const id = 'id' in p ? p.id : p.entryId
  await adminApi.updatePoi(id, { enabled: !p.enabled })
  detailOpen.value = false
  await loadPois()
}

function toggleSelectPoi(id: string, checked: boolean) {
  if (checked) {
    if (!selectedIds.value.includes(id)) selectedIds.value.push(id)
  } else {
    selectedIds.value = selectedIds.value.filter((x) => x !== id)
  }
}

const filterProvinceOptions = computed(() => {
  const set = new Set<string>()
  for (const c of cities.value) {
    if (c.province) set.add(c.province)
  }
  return [
    { value: '', label: '全部省份' },
    ...Array.from(set)
      .sort((a, b) => a.localeCompare(b, 'zh-CN'))
      .map((p) => ({ value: p, label: p }))
  ]
})
const filterCityOptions = computed(() => [
  { value: '', label: '全部城市' },
  ...cities.value
    .filter((c) => !filterProvince.value || c.province === filterProvince.value)
    .sort((a, b) => a.cityName.localeCompare(b.cityName, 'zh-CN'))
    .map((c) => ({ value: String(c.id), label: filterProvince.value ? c.cityName : `${c.cityName} (${c.province})` }))
])
const formCityOptions = computed(() =>
  cities.value.map((c) => ({ value: String(c.id), label: c.cityName, description: c.province }))
)
const filterPoiTypeOptions = computed(() => [
  { value: '', label: '全部主分类' },
  ...POI_TYPES.map((t) => ({ value: t.code, label: t.label }))
])
const formPoiTypeOptions = computed(() => POI_TYPES.map((t) => ({ value: t.code, label: t.label })))
const formTimeSlotOptions = computed(() => TIME_SLOTS.map((s) => ({ value: s.code, label: s.label })))
const filterPolarityOptions = [
  { value: '', label: '全部状态' },
  { value: 'HARD_BLOCK', label: '含闭馆/硬拦截' },
  { value: 'NEGATIVE_SOFT', label: '含负面/避坑' },
  { value: 'POSITIVE', label: '含正向亮点' }
]
const batchTagOptions = computed(() => [
  { value: '', label: '选择标签...' },
  ...poiTags.value.map((t) => ({ value: t.tagCode, label: t.tagName }))
])
const trendTierOptions = [
  { value: 'NORMAL', label: '普通' },
  { value: 'B', label: '小众升温' },
  { value: 'A', label: '近期热门' },
  { value: 'S', label: '现象爆火' }
]
const mergeModeOptions = [
  { value: 'PATCH', label: '增量模式（增删标签，保留旧标签）' },
  { value: 'SYNC', label: '同步模式（同步外部标签，保留管理员锁定）' }
]

onMounted(async () => {
  await loadMeta()
  if (typeof route.query.cityId === 'string' && route.query.cityId) {
    filterCityId.value = route.query.cityId
  }
  if (typeof route.query.keyword === 'string' && route.query.keyword) {
    keyword.value = route.query.keyword
  }
  await loadPois()
})
</script>

<template>
  <div class="space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <h1 class="text-2xl font-semibold tracking-tight">景点与状态管理</h1>
      <div class="flex items-center gap-2">
        <Button variant="outline" @click="openImport">
          <Upload class="h-4 w-4" />
          <span>批量导入</span>
        </Button>
        <Button @click="openCreate">
          <Plus class="h-4 w-4" />
          <span>新增景点</span>
        </Button>
      </div>
    </div>

    <Card class="p-4 space-y-3">
      <div class="flex flex-wrap items-center gap-3">
        <Select v-model="filterProvince" :options="filterProvinceOptions" searchable class="w-40" @change="onProvinceChange" />
        <Select v-model="filterCityId" :options="filterCityOptions" searchable class="w-44" @change="page = 1; loadPois()" />
        <Select v-model="filterPoiType" :options="filterPoiTypeOptions" class="w-36" @change="loadPois" />
        <Select v-model="filterPolarity" :options="filterPolarityOptions" class="w-36" @change="loadPois" />
        <Select v-model="poiSortBy" :options="poiSortOptions" class="w-44" @change="page = 1" />
        <Input v-model="keyword" placeholder="搜索景点名 / 城市 / 外部ID" class="w-56" @keyup.enter="page = 1; loadPois()" />
        <Button @click="page = 1; loadPois()">查询</Button>
        <Button variant="outline" @click="resetPoiFilters">重置</Button>
      </div>

      <div v-if="selectedIds.length > 0" class="flex flex-wrap items-center gap-2 rounded-lg bg-accent/60 px-3 py-2 text-xs">
        <Tags class="h-4 w-4 text-primary" />
        <span class="font-medium">已选 {{ selectedIds.length }} 项</span>
        <Select v-model="batchTagCode" :options="batchTagOptions" size="sm" searchable class="w-40" />
        <Input v-model="batchValidUntil" type="date" class="h-8 w-36 text-xs" />
        <Checkbox :checked="batchLock" label="锁定防覆盖" class="text-xs" @update:checked="batchLock = $event" />
        <Button size="sm" class="h-7" @click="applyBatchTag('add')">批量打标</Button>
        <Button size="sm" variant="outline" class="h-7" @click="applyBatchTag('remove')">批量移除</Button>
      </div>
    </Card>

    <div v-if="error" class="rounded-lg border border-destructive/30 bg-destructive/10 px-4 py-2 text-sm text-destructive">
      {{ error }}
    </div>

    <a-spin :spinning="loading">
    <Card class="overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-sm">
          <thead class="border-b bg-muted/40 text-left text-xs text-muted-foreground">
            <tr class="whitespace-nowrap">
              <th class="w-8 px-3 py-3"></th>
              <th class="px-3 py-3">景点 / 城市</th>
              <th class="px-3 py-3">分类 / 时段</th>
              <th class="px-3 py-3">热度档位</th>
              <th class="px-3 py-3">标签与状态</th>
              <th class="px-3 py-3">闭馆规则</th>
              <th class="px-3 py-3">来源</th>
              <th class="px-3 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y">
            <tr v-for="p in pagedPois" :key="p.id" class="cursor-pointer hover:bg-muted/20" @click="openDetail(p)">
              <td class="px-3 py-3" @click.stop>
                <Checkbox :checked="selectedIds.includes(p.id)" @update:checked="toggleSelectPoi(p.id, $event)" />
              </td>
              <td class="px-3 py-3">
                <div class="flex items-center gap-1.5 font-medium">
                  <span>{{ p.title }}</span>
                  <Lock v-if="p.lockedFields?.length" class="h-3.5 w-3.5 text-amber-600" />
                </div>
                <div class="text-xs text-muted-foreground">
                  {{ p.cityName }} · 基础分 {{ p.baseScore }}
                  <span v-if="p.externalId" class="ml-1 font-mono">({{ p.externalId }})</span>
                </div>
              </td>
              <td class="px-3 py-3 text-xs">
                <Badge variant="outline">{{ poiTypeLabel(p.poiType) }}</Badge>
                <div class="mt-1 text-muted-foreground">{{ dictLabel('TIME_SLOT', p.bestTimeSlot) }}</div>
              </td>
              <td class="px-3 py-3 text-xs" @click.stop>
                <Select
                  :model-value="p.trendTier || 'NORMAL'"
                  :options="trendTierOptions"
                  size="sm"
                  class="min-w-[100px]"
                  @update:model-value="onQuickTrendChange(p, $event)"
                />
                <div v-if="p.effectiveViralScore && p.effectiveViralScore > 0" class="mt-0.5 font-mono text-[11px] text-amber-600">
                  有效 +{{ p.effectiveViralScore }}
                </div>
              </td>
              <td class="px-3 py-3">
                <div class="flex flex-wrap gap-1">
                  <span
                    v-for="t in p.tags"
                    :key="t.tagCode"
                    class="inline-flex shrink-0 items-center gap-1 whitespace-nowrap rounded-full px-2 py-0.5 text-xs font-medium"
                    :class="tagChipClass(t.polarity)"
                  >
                    <span>{{ t.tagName }}</span>
                    <Lock v-if="t.lockedByAdmin" class="h-2.5 w-2.5" />
                    <span v-if="t.validUntil" class="opacity-75">~{{ t.validUntil }}</span>
                  </span>
                  <span v-if="!p.tags?.length" class="text-xs text-muted-foreground">-</span>
                </div>
              </td>
              <td class="px-3 py-3 text-xs text-muted-foreground">
                <div v-if="p.closedRules?.weekdays?.length">
                  周{{ p.closedRules.weekdays.join('/') }}闭馆
                </div>
                <div v-if="p.closedRules?.months?.length">
                  {{ p.closedRules.months.join('/') }}月闭园
                </div>
                <span v-if="!p.closedRules?.weekdays?.length && !p.closedRules?.months?.length">-</span>
              </td>
              <td class="px-3 py-3 text-xs">
                <Badge :variant="p.enabled ? 'default' : 'secondary'">{{ p.enabled ? '启用' : '停用' }}</Badge>
                <div class="mt-1 text-muted-foreground">{{ dictLabel('DATA_SOURCE', p.source, '基础精选') }}</div>
              </td>
              <td class="sticky right-0 bg-white px-3 py-3 text-right shadow-[-6px_0_10px_-6px_rgba(0,0,0,0.08)]" @click.stop>
                <a-space :size="0" split>
                  <a-button type="link" size="small" @click="openDetail(p)">详情</a-button>
                  <a-button type="link" size="small" @click="openEdit(p)">编辑</a-button>
                  <a-button type="link" size="small" danger @click="deletePoi(p)">删除</a-button>
                </a-space>
              </td>
            </tr>
            <tr v-if="!loading && pagedPois.length === 0">
              <td colspan="8" class="py-10 text-center text-muted-foreground">暂无景点数据</td>
            </tr>
          </tbody>
        </table>
      </div>
      <Pagination
        :total="pois.length"
        :page="page"
        :page-size="pageSize"
        @update:page="page = $event"
        @update:page-size="pageSize = $event"
      />
    </Card>
    </a-spin>

    <!-- Full POI Editor Modal (Sticky Header + Mask Closable) -->
    <a-modal
      v-model:open="showEditor"
      :title="editingId ? '编辑景点与标签' : '新增景点'"
      width="820px"
      :mask-closable="true"
      :footer="null"
      :body-style="{ maxHeight: '76vh', overflowY: 'auto' }"
    >
      <div class="space-y-5 pt-2">

        <div class="grid grid-cols-2 gap-3 sm:grid-cols-3">
          <div>
            <label class="mb-1 block text-xs font-medium">所属城市</label>
            <Select v-model="form.cityId" :options="formCityOptions" searchable class="w-full" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">景点名称</label>
            <Input v-model="form.title" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">外部 ID</label>
            <Input v-model="form.externalId" placeholder="选填，用于去重更新" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">主分类</label>
            <Select v-model="form.poiType" :options="formPoiTypeOptions" class="w-full" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">最佳时段</label>
            <Select v-model="form.bestTimeSlot" :options="formTimeSlotOptions" class="w-full" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">基础分 / 建议时长(分)</label>
            <div class="flex gap-2">
              <Input v-model.number="form.baseScore" type="number" />
              <Input v-model.number="form.durationMin" type="number" />
            </div>
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">门票</label>
            <Input v-model="form.ticketInfo" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">营业时间</label>
            <Input v-model="form.openHoursStatus" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">经纬度 (lat / lng)</label>
            <div class="flex gap-2">
              <Input v-model="form.latitude" placeholder="纬度" />
              <Input v-model="form.longitude" placeholder="经度" />
            </div>
          </div>
        </div>

        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-xs font-medium">简介</label>
            <Input v-model="form.summary" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">景点图片</label>
            <ImageUploadField v-model="form.imageUrl" />
          </div>
        </div>

        <!-- Periodic Closed Rules -->
        <div class="rounded-lg border p-3 space-y-2 bg-muted/20">
          <div class="flex items-center justify-between">
            <span class="text-xs font-semibold">周期闭馆规则</span>
            <Checkbox :checked="form.excludeHolidays" label="法定节假日例外开放" class="text-xs" @update:checked="form.excludeHolidays = $event" />
          </div>
          <div class="flex flex-wrap gap-1.5">
            <button
              v-for="w in WEEKDAYS"
              :key="w.num"
              type="button"
              class="rounded-md border px-2.5 py-1 text-xs"
              :class="form.closedWeekdays.includes(w.num) ? 'border-rose-500 bg-rose-500 text-white' : 'bg-background'"
              @click="toggleNum(form.closedWeekdays, w.num)"
            >
              {{ w.label }}
            </button>
          </div>
          <div class="flex flex-wrap gap-1">
            <button
              v-for="m in 12"
              :key="m"
              type="button"
              class="rounded border px-2 py-0.5 text-xs"
              :class="form.closedMonths.includes(m) ? 'border-rose-500 bg-rose-500 text-white' : 'bg-background'"
              @click="toggleNum(form.closedMonths, m)"
            >
              {{ m }}月
            </button>
          </div>
        </div>

        <!-- Field Locks -->
        <div class="rounded-lg border p-3 space-y-2">
          <div class="text-xs font-semibold">字段导入锁（锁定后批量导入不覆盖）</div>
          <div class="flex flex-wrap gap-1.5">
            <button
              v-for="f in LOCKABLE_FIELDS"
              :key="f.code"
              type="button"
              class="inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-xs"
              :class="form.lockedFields.includes(f.code) ? 'border-amber-500 bg-amber-100 text-amber-800' : 'bg-background'"
              @click="toggleStr(form.lockedFields, f.code)"
            >
              <Lock class="h-3 w-3" />
              <span>{{ f.label }}</span>
            </button>
          </div>
        </div>

        <!-- 4-Group Tag Picker -->
        <div class="rounded-lg border p-3 space-y-3">
          <div class="text-xs font-semibold">景点标签（正向 / 属性 / 负面避坑 / 硬性闭馆）</div>
          <div v-for="(list, pol) in groupedTagDict" :key="pol" class="space-y-1">
            <div class="text-[11px] font-medium text-muted-foreground">{{ pol }}</div>
            <div class="flex flex-wrap gap-1.5">
              <button
                v-for="t in list"
                :key="t.id"
                type="button"
                class="rounded-full border px-2.5 py-0.5 text-xs transition"
                :class="
                  form.tags.some((x) => x.tagCode === t.tagCode)
                    ? tagChipClass(t.polarity) + ' border-transparent'
                    : 'bg-background text-muted-foreground hover:bg-accent'
                "
                @click="toggleTagOnPoi(t)"
              >
                {{ t.tagName }}
              </button>
            </div>
          </div>

          <div v-if="form.tags.length" class="space-y-2 border-t pt-2">
            <div
              v-for="t in form.tags"
              :key="t.tagCode"
              class="flex flex-wrap items-center gap-2 rounded bg-muted/40 px-2.5 py-1.5 text-xs"
            >
              <span class="font-medium w-24">{{ t.tagName }}</span>
              <Input v-model="t.validFrom" type="date" class="h-7 w-32 text-xs" />
              <span>~</span>
              <Input v-model="t.validUntil" type="date" class="h-7 w-32 text-xs" />
              <Input v-model="t.note" placeholder="备注" class="h-7 flex-1 text-xs" />
              <Checkbox :checked="t.lockedByAdmin" label="锁定" class="text-xs" @update:checked="t.lockedByAdmin = $event" />
            </div>
          </div>
        </div>

        <div class="flex items-center justify-between pt-2">
          <div class="flex items-center gap-4 text-sm">
            <label class="flex items-center gap-2"><Switch v-model:checked="form.enabled" /><span>启用</span></label>
            <label class="flex items-center gap-2"><Switch v-model:checked="form.recommended" /><span>优选推荐</span></label>
          </div>
          <div class="flex gap-2">
            <Button variant="outline" @click="showEditor = false">取消</Button>
            <Button :disabled="saving" @click="savePoi">
              <Save class="h-4 w-4" />
              <span>{{ saving ? '保存中...' : '保存' }}</span>
            </Button>
          </div>
        </div>
      </div>
    </a-modal>

    <!-- Batch Import Modal (Sticky Header + Mask Closable) -->
    <a-modal
      v-model:open="showImport"
      title="结构化批量导入（JSON / Excel / CSV）"
      width="920px"
      :mask-closable="true"
      :footer="null"
      :body-style="{ maxHeight: '78vh', overflowY: 'auto' }"
    >
      <div class="space-y-4 pt-1">

        <div class="flex flex-wrap items-center justify-between gap-2 border-b pb-1">
          <Tabs
            :model-value="importTab"
            :items="[
              { value: 'upload', label: '文件上传 (.xlsx / .csv / .json)' },
              { value: 'json', label: '粘贴 JSON' },
              { value: 'batches', label: '导入批次与回滚' }
            ]"
            @update:model-value="(v) => (importTab = v as 'upload' | 'json' | 'batches')"
          />
          <Button variant="outline" @click="adminApi.downloadPoiTemplate()">
            <Download class="h-4 w-4" />
            <span>下载 Excel 模板</span>
          </Button>
        </div>

        <template v-if="importTab !== 'batches'">
          <div class="flex flex-wrap items-center gap-3">
            <label class="text-xs font-medium">标签合并模式：</label>
            <Select v-model="mergeMode" :options="mergeModeOptions" size="sm" class="w-72" />
          </div>

          <div v-if="importTab === 'upload'" class="rounded-lg border border-dashed p-5 text-center space-y-2">
            <input type="file" accept=".xlsx,.csv,.json" class="text-sm" @change="onFileSelected" />
          </div>

          <div v-else>
            <textarea
              v-model="rawJson"
              rows="8"
              class="w-full rounded-md border bg-background p-3 font-mono text-xs"
              placeholder='{"items":[{"cityName":"西安","title":"陕西历史博物馆","poiType":"CULTURE","addTags":[{"code":"INDOOR"},{"code":"TEMP_CLOSED","validUntil":"2026-06-30"}]}]}'
            />
          </div>

          <div class="flex gap-2">
            <Button variant="outline" :disabled="importBusy" @click="runPreview">
              <span>{{ importBusy ? '解析中...' : '第一步：预检 Diff' }}</span>
            </Button>
            <Button v-if="previewData" :disabled="importBusy" @click="runCommit">
              <CheckCircle2 class="h-4 w-4" />
              <span>第二步：确认提交落库</span>
            </Button>
          </div>

          <div v-if="previewData" class="space-y-3 rounded-lg border p-4 bg-muted/20">
            <div class="flex flex-wrap gap-2 text-xs font-medium">
              <Badge>总计 {{ previewData.totalRows }}</Badge>
              <Badge class="bg-emerald-600 text-white">新增 {{ previewData.insertCount }}</Badge>
              <Badge class="bg-sky-600 text-white">更新 {{ previewData.updateCount }}</Badge>
              <Badge variant="secondary">跳过 {{ previewData.skipCount }}</Badge>
              <Badge v-if="previewData.conflictCount" class="bg-amber-500 text-white">疑似重复 {{ previewData.conflictCount }}</Badge>
              <Badge v-if="previewData.failedCount" class="bg-rose-600 text-white">失败 {{ previewData.failedCount }}</Badge>
            </div>
            <div class="max-h-64 overflow-y-auto rounded border bg-background">
              <table class="w-full text-xs">
                <thead class="border-b bg-muted/40 text-left">
                  <tr>
                    <th class="px-3 py-2">行</th>
                    <th class="px-3 py-2">动作</th>
                    <th class="px-3 py-2">城市 / 景点</th>
                    <th class="px-3 py-2">变更与保护明细</th>
                  </tr>
                </thead>
                <tbody class="divide-y">
                  <tr v-for="r in previewData.rows" :key="r.rowIndex">
                    <td class="px-3 py-2 font-mono">{{ r.rowIndex }}</td>
                    <td class="px-3 py-2 font-semibold">{{ r.action }}</td>
                    <td class="px-3 py-2">{{ r.cityName }} · {{ r.title }}</td>
                    <td class="px-3 py-2">
                      <div>{{ r.changes.join('；') || r.message }}</div>
                      <div v-if="r.lockedSkips.length" class="text-amber-600 flex items-center gap-1 mt-0.5">
                        <AlertTriangle class="h-3 w-3" />
                        <span>已跳过锁定：{{ r.lockedSkips.join(', ') }}</span>
                      </div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </template>

        <template v-else>
          <div class="overflow-x-auto rounded border">
            <table class="w-full text-xs">
              <thead class="border-b bg-muted/40 text-left">
                <tr>
                  <th class="px-3 py-2">批次号</th>
                  <th class="px-3 py-2">文件 / 模式</th>
                  <th class="px-3 py-2">统计 (增/改/跳/败)</th>
                  <th class="px-3 py-2">状态</th>
                  <th class="px-3 py-2 text-right">操作</th>
                </tr>
              </thead>
              <tbody class="divide-y">
                <tr v-for="b in batches" :key="b.id">
                  <td class="px-3 py-2 font-mono">{{ b.batchNo }}</td>
                  <td class="px-3 py-2">{{ b.fileName }} ({{ b.format }} / {{ b.mergeMode }})</td>
                  <td class="px-3 py-2 font-mono">{{ b.insertedCount }} / {{ b.updatedCount }} / {{ b.skippedCount }} / {{ b.failedCount }}</td>
                  <td class="px-3 py-2">
                    <Badge :variant="b.status === 'COMMITTED' ? 'default' : 'secondary'">{{ dictLabel('BATCH_STATUS', b.status) }}</Badge>
                  </td>
                  <td class="px-3 py-2 text-right">
                    <Button v-if="b.status === 'COMMITTED'" variant="outline" size="sm" class="h-7" @click="rollbackBatch(b)">
                      <RotateCcw class="h-3 w-3" />
                      <span>回滚</span>
                    </Button>
                  </td>
                </tr>
                <tr v-if="batches.length === 0">
                  <td colspan="5" class="py-8 text-center text-muted-foreground">暂无导入记录</td>
                </tr>
              </tbody>
            </table>
          </div>
        </template>
      </div>
    </a-modal>

    <PoiDetailDrawer
      v-model:open="detailOpen"
      :poi="detailPoi"
      allow-edit
      @edit="editFromDrawer"
      @toggle-enabled="toggleEnabledFromDrawer"
    />
  </div>
</template>
