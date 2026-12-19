<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { CloudSun, Snowflake, CloudRain, Sun, Droplets, Pencil } from 'lucide-vue-next'
import { message } from 'ant-design-vue'
import { adminApi, type AdminWeatherDailyRecord } from '@/lib/api'

const props = withDefaults(
  defineProps<{
    rows: AdminWeatherDailyRecord[]
    loading?: boolean
    editable?: boolean
  }>(),
  {
    loading: false,
    editable: true
  }
)

const emit = defineEmits<{
  (e: 'updated'): void
}>()

const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
const WEATHER_PRESETS = ['晴', '多云', '阴', '小雨', '中雨', '大雨', '小雪', '中雪', '大雪', '雨夹雪']

const hoveredIndex = ref<number | null>(null)
const editModalOpen = ref(false)
const saving = ref(false)
const editingRow = ref<AdminWeatherDailyRecord | null>(null)
const editForm = ref({
  weatherText: '',
  tempMin: 0,
  tempMax: 0,
  precipitationMm: 0,
  snowfallCm: 0
})

const days = computed(() => props.rows.slice(0, 7))

function formatShortDate(iso: string) {
  const parts = iso.split('-')
  return parts.length === 3 ? `${parts[1]}/${parts[2]}` : iso
}

function formatWeekday(iso: string, index: number) {
  if (index === 0) return '今天'
  if (index === 1) return '明天'
  const d = new Date(iso + 'T00:00:00')
  return Number.isNaN(d.getTime()) ? '' : WEEKDAYS[d.getDay()]
}

function isRowSnow(row: AdminWeatherDailyRecord) {
  return (row.snowfallCm ?? 0) > 0 || (row.weatherText || '').includes('雪')
}

function isRowRain(row: AdminWeatherDailyRecord) {
  return (row.precipitationMm ?? 0) >= 1 || (row.weatherText || '').includes('雨')
}

// Responsive SVG Coordinate Geometry synced 1:1 with container pixel width via ResizeObserver
const chartContainerRef = ref<HTMLElement | null>(null)
const svgW = ref(700)
const SVG_H = 176
const PAD_TOP = 34
const PAD_BOTTOM = 34

let resizeObserver: ResizeObserver | null = null
watch(
  chartContainerRef,
  (el) => {
    resizeObserver?.disconnect()
    resizeObserver = null
    if (!el) return
    const syncWidth = () => {
      const w = Math.round(el.clientWidth || el.getBoundingClientRect().width || 0)
      if (w > 0) svgW.value = Math.max(560, w)
    }
    syncWidth()
    resizeObserver = new ResizeObserver((entries) => {
      for (const entry of entries) {
        const w = Math.round(entry.contentRect.width)
        if (w > 0) svgW.value = Math.max(560, w)
      }
    })
    resizeObserver.observe(el)
  },
  { immediate: true, flush: 'post' }
)
onBeforeUnmount(() => {
  resizeObserver?.disconnect()
})

const chartGeometry = computed(() => {
  const list = days.value
  const n = list.length
  const width = svgW.value
  if (n === 0) {
    return { highPts: [], lowPts: [], highPath: '', lowPath: '', areaPath: '' }
  }

  const allTemps: number[] = []
  for (const r of list) {
    if (r.tempMax != null) allTemps.push(Number(r.tempMax))
    if (r.tempMin != null) allTemps.push(Number(r.tempMin))
  }
  const minT = allTemps.length ? Math.min(...allTemps) : 0
  const maxT = allTemps.length ? Math.max(...allTemps) : 20
  const span = Math.max(4, maxT - minT)
  const plotH = SVG_H - PAD_TOP - PAD_BOTTOM

  const colW = width / n
  const toY = (t: number) => PAD_TOP + (1 - (t - minT) / span) * plotH

  const highPts = list.map((r, i) => {
    const val = Number(r.tempMax ?? r.tempMin ?? 0)
    return { x: colW * (i + 0.5), y: toY(val), val }
  })
  const lowPts = list.map((r, i) => {
    const val = Number(r.tempMin ?? r.tempMax ?? 0)
    return { x: colW * (i + 0.5), y: toY(val), val }
  })

  const buildSmoothPath = (pts: { x: number; y: number }[]) => {
    if (pts.length === 0) return ''
    if (pts.length === 1) return `M ${pts[0].x} ${pts[0].y}`
    let d = `M ${pts[0].x.toFixed(1)} ${pts[0].y.toFixed(1)}`
    for (let i = 0; i < pts.length - 1; i++) {
      const p0 = pts[i]
      const p1 = pts[i + 1]
      const cx = ((p0.x + p1.x) / 2).toFixed(1)
      d += ` C ${cx} ${p0.y.toFixed(1)}, ${cx} ${p1.y.toFixed(1)}, ${p1.x.toFixed(1)} ${p1.y.toFixed(1)}`
    }
    return d
  }

  const highPath = buildSmoothPath(highPts)
  const lowPath = buildSmoothPath(lowPts)

  // Closed polygon between high curve and reversed low curve
  let areaPath = ''
  if (highPts.length >= 2) {
    const revLow = [...lowPts].reverse()
    let lowRevSegment = `L ${revLow[0].x.toFixed(1)} ${revLow[0].y.toFixed(1)}`
    for (let i = 0; i < revLow.length - 1; i++) {
      const p0 = revLow[i]
      const p1 = revLow[i + 1]
      const cx = ((p0.x + p1.x) / 2).toFixed(1)
      lowRevSegment += ` C ${cx} ${p0.y.toFixed(1)}, ${cx} ${p1.y.toFixed(1)}, ${p1.x.toFixed(1)} ${p1.y.toFixed(1)}`
    }
    areaPath = `${highPath} ${lowRevSegment} Z`
  }

  return { highPts, lowPts, highPath, lowPath, areaPath }
})

function openEditModal(row: AdminWeatherDailyRecord) {
  if (!props.editable) return
  editingRow.value = row
  editForm.value = {
    weatherText: row.weatherText || '',
    tempMin: Number(row.tempMin ?? 0),
    tempMax: Number(row.tempMax ?? 0),
    precipitationMm: Number(row.precipitationMm ?? 0),
    snowfallCm: Number(row.snowfallCm ?? 0)
  }
  editModalOpen.value = true
}

async function submitEdit() {
  if (!editingRow.value) return
  if (Number(editForm.value.tempMin) > Number(editForm.value.tempMax)) {
    message.warning('最低温不能高于最高温')
    return
  }
  saving.value = true
  try {
    await adminApi.updateWeatherDaily(editingRow.value.id, {
      weatherText: editForm.value.weatherText.trim() || '多云',
      tempMin: Number(editForm.value.tempMin),
      tempMax: Number(editForm.value.tempMax),
      precipitationMm: Number(editForm.value.precipitationMm || 0),
      snowfallCm: Number(editForm.value.snowfallCm || 0)
    })
    message.success('已更新该日天气数据')
    editModalOpen.value = false
    emit('updated')
  } catch (e: unknown) {
    message.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="w-full">
    <a-spin :spinning="loading">
      <div
        v-if="days.length > 0"
        class="overflow-x-auto rounded-xl border bg-gradient-to-b from-sky-50/60 via-white to-slate-50/50 p-4"
      >
        <div ref="chartContainerRef" class="min-w-[560px]">
          <!-- Top Strip: Weekday + Date + Icon + Condition -->
          <div class="grid" :style="{ gridTemplateColumns: `repeat(${days.length}, minmax(0, 1fr))` }">
            <div
              v-for="(day, idx) in days"
              :key="day.id"
              class="group flex flex-col items-center rounded-t-lg px-1.5 py-2 transition-colors"
              :class="[
                editable ? 'cursor-pointer' : '',
                hoveredIndex === idx ? 'bg-sky-100/50' : 'hover:bg-sky-50/70'
              ]"
              @mouseenter="hoveredIndex = idx"
              @mouseleave="hoveredIndex = null"
              @click="openEditModal(day)"
            >
              <div class="flex items-center gap-1">
                <span class="text-xs font-semibold text-slate-700">{{ formatWeekday(day.forecastDate, idx) }}</span>
                <Pencil
                  v-if="editable"
                  class="h-3 w-3 text-slate-400 opacity-0 transition-opacity group-hover:opacity-100"
                />
              </div>
              <span class="mt-0.5 font-mono text-[11px] text-slate-400">{{ formatShortDate(day.forecastDate) }}</span>

              <div class="my-2 flex h-8 w-8 items-center justify-center rounded-full bg-white shadow-sm ring-1 ring-slate-100">
                <Snowflake v-if="isRowSnow(day)" class="h-4 w-4 text-sky-500" />
                <CloudRain v-else-if="isRowRain(day)" class="h-4 w-4 text-blue-500" />
                <Sun v-else-if="(day.tempMax ?? 0) >= 20" class="h-4 w-4 text-amber-500" />
                <CloudSun v-else class="h-4 w-4 text-slate-500" />
              </div>

              <span class="max-w-full truncate text-xs font-medium text-slate-700">{{ day.weatherText || '--' }}</span>
            </div>
          </div>

          <!-- Center Dual-Curve Temperature Trend SVG -->
          <div class="relative my-1">
            <svg :viewBox="`0 0 ${svgW} ${SVG_H}`" class="block h-[176px] w-full overflow-visible select-none">
              <defs>
                <linearGradient id="tempBandGrad" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#f97316" stop-opacity="0.16" />
                  <stop offset="100%" stop-color="#3b82f6" stop-opacity="0.10" />
                </linearGradient>
              </defs>

              <!-- Subtle vertical hover column guide -->
              <rect
                v-if="hoveredIndex !== null && days.length > 0"
                :x="(svgW / days.length) * hoveredIndex"
                y="0"
                :width="svgW / days.length"
                :height="SVG_H"
                fill="#e0f2fe"
                fill-opacity="0.45"
                rx="6"
              />

              <!-- Shaded band between high & low curves -->
              <path v-if="chartGeometry.areaPath" :d="chartGeometry.areaPath" fill="url(#tempBandGrad)" />

              <!-- High Temp Smooth Curve -->
              <path
                v-if="chartGeometry.highPath"
                :d="chartGeometry.highPath"
                fill="none"
                stroke="#f97316"
                stroke-width="2.5"
                stroke-linecap="round"
              />

              <!-- Low Temp Smooth Curve -->
              <path
                v-if="chartGeometry.lowPath"
                :d="chartGeometry.lowPath"
                fill="none"
                stroke="#3b82f6"
                stroke-width="2.5"
                stroke-linecap="round"
              />

              <!-- Interactive vertical hit areas + dots + temperature labels -->
              <g v-for="(day, idx) in days" :key="`pt-${day.id}`">
                <!-- Dashed connector between high & low point -->
                <line
                  :x1="chartGeometry.highPts[idx].x"
                  :y1="chartGeometry.highPts[idx].y"
                  :x2="chartGeometry.lowPts[idx].x"
                  :y2="chartGeometry.lowPts[idx].y"
                  stroke="#cbd5e1"
                  stroke-dasharray="2 3"
                  stroke-width="1"
                />

                <!-- High point -->
                <circle
                  :cx="chartGeometry.highPts[idx].x"
                  :cy="chartGeometry.highPts[idx].y"
                  :r="hoveredIndex === idx ? 5.5 : 4"
                  fill="#ffffff"
                  stroke="#f97316"
                  stroke-width="2.5"
                />
                <text
                  :x="chartGeometry.highPts[idx].x"
                  :y="chartGeometry.highPts[idx].y - 11"
                  text-anchor="middle"
                  class="fill-orange-600 font-mono text-[13px] font-semibold"
                >
                  {{ chartGeometry.highPts[idx].val }}°
                </text>

                <!-- Low point -->
                <circle
                  :cx="chartGeometry.lowPts[idx].x"
                  :cy="chartGeometry.lowPts[idx].y"
                  :r="hoveredIndex === idx ? 5.5 : 4"
                  fill="#ffffff"
                  stroke="#3b82f6"
                  stroke-width="2.5"
                />
                <text
                  :x="chartGeometry.lowPts[idx].x"
                  :y="chartGeometry.lowPts[idx].y + 20"
                  text-anchor="middle"
                  class="fill-blue-600 font-mono text-[13px] font-semibold"
                >
                  {{ chartGeometry.lowPts[idx].val }}°
                </text>

                <!-- Transparent click/hover overlay per column -->
                <rect
                  :x="(svgW / days.length) * idx"
                  y="0"
                  :width="svgW / days.length"
                  :height="SVG_H"
                  fill="transparent"
                  :class="editable ? 'cursor-pointer' : ''"
                  @mouseenter="hoveredIndex = idx"
                  @mouseleave="hoveredIndex = null"
                  @click="openEditModal(day)"
                />
              </g>
            </svg>
          </div>

          <!-- Bottom Strip: Precipitation / Snowfall + Edit trigger -->
          <div class="grid border-t border-slate-100 pt-2" :style="{ gridTemplateColumns: `repeat(${days.length}, minmax(0, 1fr))` }">
            <div
              v-for="(day, idx) in days"
              :key="`foot-${day.id}`"
              class="flex flex-col items-center gap-1 rounded-b-lg px-1 py-1.5 transition-colors"
              :class="[
                editable ? 'cursor-pointer' : '',
                hoveredIndex === idx ? 'bg-sky-100/50' : 'hover:bg-sky-50/70'
              ]"
              @mouseenter="hoveredIndex = idx"
              @mouseleave="hoveredIndex = null"
              @click="openEditModal(day)"
            >
              <div class="flex items-center gap-1 text-[11px] text-slate-500">
                <Droplets class="h-3 w-3 text-blue-400" />
                <span class="font-mono">{{ day.precipitationMm ?? 0 }}mm</span>
              </div>
              <span
                v-if="(day.snowfallCm ?? 0) > 0"
                class="rounded-full bg-sky-100 px-1.5 py-0.5 font-mono text-[10px] font-medium text-sky-700"
              >
                雪 {{ day.snowfallCm }}cm
              </span>
              <a-button
                v-if="editable"
                type="link"
                size="small"
                class="!h-5 !px-1 text-[11px]"
                @click.stop="openEditModal(day)"
              >
                修改
              </a-button>
            </div>
          </div>
        </div>
      </div>

      <div v-else class="rounded-lg border border-dashed py-10 text-center text-xs text-muted-foreground">
        {{ loading ? '加载中…' : '暂无未来 7 日天气预报数据' }}
      </div>
    </a-spin>

    <!-- Edit Modal -->
    <a-modal
      v-model:open="editModalOpen"
      :title="`修改天气 · ${editingRow?.cityName || ''} (${editingRow?.forecastDate || ''})`"
      :confirm-loading="saving"
      ok-text="保存修改"
      cancel-text="取消"
      :mask-closable="true"
      @ok="submitEdit"
    >
      <a-form layout="vertical" class="mt-3">
        <a-form-item label="天气状况">
          <a-input v-model:value="editForm.weatherText" placeholder="如：晴、多云、小雨、中雪" />
          <div class="mt-2 flex flex-wrap gap-1.5">
            <a-tag
              v-for="preset in WEATHER_PRESETS"
              :key="preset"
              :color="editForm.weatherText === preset ? 'blue' : undefined"
              class="cursor-pointer select-none"
              @click="editForm.weatherText = preset"
            >
              {{ preset }}
            </a-tag>
          </div>
        </a-form-item>

        <div class="grid grid-cols-2 gap-3">
          <a-form-item label="最低气温 (℃)">
            <a-input-number v-model:value="editForm.tempMin" :min="-60" :max="60" class="!w-full" />
          </a-form-item>
          <a-form-item label="最高气温 (℃)">
            <a-input-number v-model:value="editForm.tempMax" :min="-60" :max="60" class="!w-full" />
          </a-form-item>
        </div>

        <div class="grid grid-cols-2 gap-3">
          <a-form-item label="降水量 (mm)">
            <a-input-number v-model:value="editForm.precipitationMm" :min="0" :max="500" :step="0.5" class="!w-full" />
          </a-form-item>
          <a-form-item label="降雪量 (cm)">
            <a-input-number v-model:value="editForm.snowfallCm" :min="0" :max="200" :step="0.5" class="!w-full" />
          </a-form-item>
        </div>
      </a-form>
    </a-modal>
  </div>
</template>
