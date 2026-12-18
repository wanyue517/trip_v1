<script setup lang="ts">
import { computed, ref } from 'vue'
import { dictLabel } from '@/lib/dict'

const props = withDefaults(
  defineProps<{
    mode?: 'object' | 'diff'
    beforeJson?: string | null
    afterJson?: string | null
    dataJson?: string | null
    title?: string
    compact?: boolean
  }>(),
  {
    mode: 'object',
    compact: false
  }
)

const showRaw = ref(false)

const FIELD_META: Record<string, { label: string; dict?: string; suffix?: string; prefix?: string; hide?: boolean }> = {
  // POI & Guide fields
  cityId: { label: '城市 ID', hide: true },
  cityCode: { label: '城市编码', hide: true },
  cityName: { label: '所属城市' },
  title: { label: '景点名称' },
  category: { label: '分类', dict: 'GUIDE_CATEGORY' },
  poiType: { label: '景点类型', dict: 'POI_TYPE' },
  scenicLevel: { label: '景区等级', dict: 'SCENIC_LEVEL' },
  address: { label: '详细地址' },
  contactPhone: { label: '咨询电话' },
  externalRating: { label: '高德评分', suffix: ' 分' },
  ticketInfo: { label: '门票信息' },
  ticketPriceMin: { label: '最低票价', prefix: '¥' },
  ticketPriceMax: { label: '最高票价', prefix: '¥' },
  freePolicy: { label: '免票政策' },
  openHoursStatus: { label: '开放状态' },
  openTimeRange: { label: '营业时段' },
  lastEntryTime: { label: '最晚入园' },
  altitudeM: { label: '海拔', suffix: ' 米' },
  summary: { label: '景点简介' },
  status: { label: '运营状态', dict: 'POI_STATUS' },
  bookingLeadDays: { label: '提前预约', suffix: ' 天' },
  bookingDifficulty: { label: '预约难度', dict: 'BOOKING_DIFFICULTY' },
  bookingChannel: { label: '预约渠道' },
  amapPoiId: { label: '高德 POI ID' },
  latitude: { label: '纬度' },
  longitude: { label: '经度' },
  enabled: { label: '启用状态' },
  // Advisory fields
  targetName: { label: '关联对象' },
  advisoryType: { label: '预警类型', dict: 'ADVISORY_TYPE' },
  severity: { label: '严重程度', dict: 'SEVERITY' },
  scorePenalty: { label: '推荐扣分' },
  // AI Intent fields
  origin: { label: '出发城市' },
  originCode: { label: '出发编码', hide: true },
  rawPlaces: { label: '提及地点' },
  mustVisit: { label: '目标目的地' },
  excluded: { label: '排除地点' },
  cityPinnedPois: { label: '指定景点' },
  startDate: { label: '出发日期' },
  endDate: { label: '返程日期' },
  days: { label: '行程天数', suffix: ' 天' },
  returnMode: { label: '返程方式' },
  endCity: { label: '终点城市' },
  travelers: { label: '出行人数', suffix: ' 人' },
  travelersAssumed: { label: '默认人数', hide: true },
  budgetMax: { label: '预算上限', prefix: '¥' },
  budgetScope: { label: '预算口径' },
  forbiddenModes: { label: '禁用交通', dict: 'TRANSPORT_MODE' },
  preferredModes: { label: '偏好交通', dict: 'TRANSPORT_MODE' },
  pace: { label: '行程节奏' },
  interests: { label: '兴趣偏好' },
  missingFields: { label: '待补信息' },
  assumptions: { label: '默认假定' },
  roundTripEffective: { label: '往返行程' }
}

const SPECIAL_VALUE_MAP: Record<string, string> = {
  ROUND_TRIP: '往返',
  OPEN_JAW: '单程 / 异地结束',
  PER_PERSON: '人均',
  TOTAL: '总预算',
  RELAXED: '休闲慢游',
  MODERATE: '张弛适度',
  INTENSIVE: '紧凑特种兵'
}

function parseJson(raw?: string | null): Record<string, unknown> | null {
  if (!raw || !raw.trim()) return null
  try {
    const parsed = JSON.parse(raw)
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
      return parsed as Record<string, unknown>
    }
    return { 内容: parsed }
  } catch {
    return null
  }
}

function formatVal(key: string, val: unknown): string {
  if (val === null || val === undefined || val === '') return '—'
  const meta = FIELD_META[key]
  if (typeof val === 'boolean') return val ? '是' : '否'
  if (Array.isArray(val)) {
    if (val.length === 0) return '—'
    return val
      .map((item) => {
        const s = String(item)
        if (meta?.dict) return dictLabel(meta.dict, s, s)
        return SPECIAL_VALUE_MAP[s] ?? s
      })
      .join('、')
  }
  if (typeof val === 'object') {
    const entries = Object.entries(val as Record<string, unknown>)
    if (entries.length === 0) return '—'
    return entries.map(([k, v]) => `${k}: ${Array.isArray(v) ? v.join('、') : String(v)}`).join('；')
  }
  const str = String(val)
  if (meta?.dict) return dictLabel(meta.dict, str, str)
  if (SPECIAL_VALUE_MAP[str]) return SPECIAL_VALUE_MAP[str]
  return `${meta?.prefix || ''}${str}${meta?.suffix || ''}`
}

function fieldLabel(key: string): string {
  return FIELD_META[key]?.label || key
}

const beforeObj = computed(() => parseJson(props.beforeJson))
const afterObj = computed(() => parseJson(props.afterJson))
const singleObj = computed(() => parseJson(props.dataJson ?? props.afterJson))

const singleEntries = computed(() => {
  const obj = singleObj.value
  if (!obj) return []
  return Object.entries(obj)
    .filter(([k, v]) => {
      if (FIELD_META[k]?.hide) return false
      if (v === null || v === undefined || v === '') return false
      if (Array.isArray(v) && v.length === 0) return false
      if (typeof v === 'object' && !Array.isArray(v) && Object.keys(v as object).length === 0) return false
      return true
    })
    .map(([k, v]) => ({
      key: k,
      label: fieldLabel(k),
      value: formatVal(k, v),
      wide: ['address', 'summary', 'ticketInfo', 'openHoursStatus', 'freePolicy', 'bookingChannel', 'assumptions'].includes(k)
    }))
})

const diffRows = computed(() => {
  const b = beforeObj.value || {}
  const a = afterObj.value || {}
  const keys = Array.from(new Set([...Object.keys(b), ...Object.keys(a)])).filter((k) => !FIELD_META[k]?.hide)
  return keys.map((k) => {
    const bv = formatVal(k, b[k])
    const av = formatVal(k, a[k])
    return {
      key: k,
      label: fieldLabel(k),
      before: bv,
      after: av,
      changed: bv !== av
    }
  })
})

const rawDisplay = computed(() => {
  if (props.mode === 'diff') {
    return JSON.stringify({ before: beforeObj.value ?? {}, after: afterObj.value ?? {} }, null, 2)
  }
  const parsed = singleObj.value
  if (parsed) return JSON.stringify(parsed, null, 2)
  return props.dataJson || props.afterJson || ''
})
</script>

<template>
  <div class="space-y-2">
    <div class="flex items-center justify-between gap-2">
      <span v-if="title" class="text-xs font-semibold text-slate-600">{{ title }}</span>
      <span v-else />
      <button
        type="button"
        class="cursor-pointer border-0 bg-transparent p-0 text-[11px] text-slate-400 transition-colors hover:text-slate-600"
        @click="showRaw = !showRaw"
      >
        {{ showRaw ? '返回视图' : '原始 JSON' }}
      </button>
    </div>

    <template v-if="showRaw">
      <pre class="m-0 max-h-72 overflow-auto rounded-md border border-slate-200 bg-slate-50 p-3 font-mono text-xs text-slate-700">{{ rawDisplay }}</pre>
    </template>

    <template v-else-if="mode === 'diff'">
      <div class="overflow-hidden rounded-md border border-slate-200">
        <table class="w-full text-left text-xs">
          <thead class="border-b border-slate-200 bg-slate-50 text-slate-500">
            <tr>
              <th class="w-32 px-3 py-2 font-medium">字段</th>
              <th class="px-3 py-2 font-medium">变更前</th>
              <th class="px-3 py-2 font-medium">变更后</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr v-for="row in diffRows" :key="row.key" :class="row.changed ? 'bg-emerald-50/40' : ''">
              <td class="px-3 py-2 font-medium text-slate-700">{{ row.label }}</td>
              <td class="px-3 py-2 text-slate-500" :class="row.changed && row.before !== '—' ? 'line-through opacity-75' : ''">
                {{ row.before }}
              </td>
              <td class="px-3 py-2 font-medium" :class="row.changed ? 'text-emerald-700' : 'text-slate-700'">
                {{ row.after }}
              </td>
            </tr>
            <tr v-if="diffRows.length === 0">
              <td colspan="3" class="px-3 py-6 text-center text-slate-400">暂无字段差异</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>

    <template v-else>
      <a-descriptions
        v-if="singleEntries.length > 0"
        bordered
        size="small"
        :column="compact ? 1 : 2"
        :label-style="{ width: '108px', color: '#64748b', background: '#f8fafc', fontSize: '12px' }"
        :content-style="{ fontSize: '12px', color: '#0f172a' }"
      >
        <a-descriptions-item
          v-for="item in singleEntries"
          :key="item.key"
          :label="item.label"
          :span="!compact && item.wide ? 2 : 1"
        >
          {{ item.value }}
        </a-descriptions-item>
      </a-descriptions>
      <div v-else class="rounded-md border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-500">
        {{ dataJson || afterJson || '暂无结构化内容' }}
      </div>
    </template>
  </div>
</template>
