<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import {
  MapPin,
  Clock,
  Ticket,
  Star,
  CalendarClock,
  Compass,
  AlertTriangle,
  ExternalLink,
  Pencil
} from 'lucide-vue-next'
import Drawer from '@/components/ui/Drawer.vue'
import Badge from '@/components/ui/Badge.vue'
import Button from '@/components/ui/Button.vue'
import type { AdminPoiItem, KbGuideEntry } from '@/lib/api'
import { dictLabel, dictVariant } from '@/lib/dict'

export type AnyPoiRecord = AdminPoiItem | KbGuideEntry

const props = defineProps<{
  open: boolean
  poi: AnyPoiRecord | null
  allowEdit?: boolean
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  edit: [poi: AnyPoiRecord]
  toggleEnabled: [poi: AnyPoiRecord]
}>()

const router = useRouter()

const isAdminPoi = computed(() => Boolean(props.poi && 'id' in props.poi))

const normalized = computed(() => {
  const p = props.poi
  if (!p) return null
  const id = 'id' in p ? p.id : p.entryId
  return {
    id,
    cityId: p.cityId ? String(p.cityId) : undefined,
    cityName: p.cityName || '未知城市',
    cityCode: p.cityCode || '',
    title: p.title,
    summary: p.summary || '',
    imageUrl: p.imageUrl || '',
    category: p.category || 'SPOT',
    poiType: p.poiType || '',
    baseScore: p.baseScore,
    bestTimeSlot: p.bestTimeSlot || '',
    durationMin: p.durationMin,
    ticketInfo: p.ticketInfo || '',
    priceRange: p.priceRange || '',
    openHoursStatus: p.openHoursStatus || '',
    transitConvenience: p.transitConvenience || '',
    latitude: p.latitude,
    longitude: p.longitude,
    source: p.source || '',
    externalId: 'externalId' in p ? p.externalId : undefined,
    status: p.status || (p.enabled ? 'ACTIVE' : 'INACTIVE'),
    enabled: p.enabled,
    recommended: p.recommended,
    isRouteAnchor: Boolean(p.isRouteAnchor),
    anchorName: p.anchorName || '',
    reservationRequired: Boolean(p.reservationRequired),
    bookingLeadDays: p.bookingLeadDays ?? 0,
    bookingDifficulty: p.bookingDifficulty || '',
    bookingChannel: p.bookingChannel || '',
    crowdLevel: p.crowdLevel || '',
    pitfallWarning: p.pitfallWarning || '',
    scenicLevel: 'scenicLevel' in p ? p.scenicLevel || '' : '',
    altitudeM: 'altitudeM' in p ? p.altitudeM : undefined,
    address: 'address' in p ? p.address || '' : '',
    contactPhone: 'contactPhone' in p ? p.contactPhone || '' : '',
    ticketPriceMin: 'ticketPriceMin' in p ? p.ticketPriceMin : undefined,
    ticketPriceMax: 'ticketPriceMax' in p ? p.ticketPriceMax : undefined,
    freePolicy: 'freePolicy' in p ? p.freePolicy || '' : '',
    openTimeRange: 'openTimeRange' in p ? p.openTimeRange || '' : '',
    lastEntryTime: 'lastEntryTime' in p ? p.lastEntryTime || '' : '',
    amapPoiId: 'amapPoiId' in p ? p.amapPoiId || '' : '',
    externalRating: 'externalRating' in p ? p.externalRating : undefined,
    lastVerifiedAt: 'lastVerifiedAt' in p ? p.lastVerifiedAt || '' : '',
    updatedAt: 'updatedAt' in p ? p.updatedAt : undefined,
    tags: 'tags' in p && Array.isArray(p.tags) ? p.tags : []
  }
})

function goCity() {
  if (!normalized.value?.cityId) return
  emit('update:open', false)
  router.push(`/cities/${normalized.value.cityId}`)
}

function goPoisPage() {
  if (!normalized.value) return
  emit('update:open', false)
  router.push({ path: '/pois', query: { keyword: normalized.value.title } })
}
</script>

<template>
  <Drawer
    :open="open"
    :title="normalized?.title || '景点详情'"
    :subtitle="normalized ? `${normalized.cityName}${normalized.anchorName ? ` · 锚点：${normalized.anchorName}` : ''}` : ''"
    width-class="max-w-xl"
    @update:open="emit('update:open', $event)"
  >
    <template #badges v-if="normalized">
      <Badge v-if="normalized.scenicLevel && normalized.scenicLevel !== 'NONE'" :variant="dictVariant('SCENIC_LEVEL', normalized.scenicLevel)">
        {{ dictLabel('SCENIC_LEVEL', normalized.scenicLevel) }}
      </Badge>
      <Badge v-if="normalized.isRouteAnchor" variant="default">路线锚点</Badge>
      <Badge :variant="dictVariant('GUIDE_CATEGORY', normalized.category)">
        {{ dictLabel('GUIDE_CATEGORY', normalized.category) }}
      </Badge>
      <Badge v-if="normalized.poiType" :variant="dictVariant('POI_TYPE', normalized.poiType)">
        {{ dictLabel('POI_TYPE', normalized.poiType) }}
      </Badge>
      <Badge :variant="dictVariant('POI_STATUS', normalized.status)">
        {{ dictLabel('POI_STATUS', normalized.status) }}
      </Badge>
      <Badge v-if="normalized.source" :variant="dictVariant('DATA_SOURCE', normalized.source)">
        {{ dictLabel('DATA_SOURCE', normalized.source) }}
      </Badge>
    </template>

    <div v-if="normalized" class="space-y-5 text-sm">
      <div v-if="normalized.imageUrl" class="overflow-hidden rounded-lg border bg-muted/30">
        <img :src="normalized.imageUrl" :alt="normalized.title" class="h-44 w-full object-cover" />
      </div>

      <div v-if="normalized.summary" class="rounded-lg border bg-muted/20 p-3.5 leading-relaxed text-foreground">
        {{ normalized.summary }}
      </div>

      <div v-if="normalized.pitfallWarning" class="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-xs text-destructive">
        <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0" />
        <div>
          <div class="font-medium">避坑提示</div>
          <p class="mt-0.5">{{ normalized.pitfallWarning }}</p>
        </div>
      </div>

      <section class="space-y-2.5">
        <h3 class="text-xs font-semibold uppercase tracking-wider text-muted-foreground">基础信息</h3>
        <div class="grid grid-cols-2 gap-3 rounded-lg border p-3.5 text-xs">
          <div class="space-y-0.5">
            <div class="text-muted-foreground">所属城市</div>
            <button
              v-if="normalized.cityId"
              type="button"
              class="inline-flex items-center gap-1 font-medium text-primary hover:underline"
              @click="goCity"
            >
              <MapPin class="h-3.5 w-3.5" />
              {{ normalized.cityName }}
            </button>
            <div v-else class="font-medium">{{ normalized.cityName }}</div>
          </div>

          <div class="space-y-0.5">
            <div class="text-muted-foreground">基础评分</div>
            <div class="inline-flex items-center gap-1 font-medium">
              <Star class="h-3.5 w-3.5 text-amber-500" />
              {{ normalized.baseScore !== undefined ? normalized.baseScore : '-' }}
            </div>
          </div>

          <div class="space-y-0.5">
            <div class="text-muted-foreground">建议游玩时长</div>
            <div class="inline-flex items-center gap-1 font-medium">
              <Clock class="h-3.5 w-3.5 text-muted-foreground" />
              {{ normalized.durationMin ? `${normalized.durationMin} 分钟` : '-' }}
            </div>
          </div>

          <div class="space-y-0.5">
            <div class="text-muted-foreground">最佳时段</div>
            <div class="font-medium">
              {{ normalized.bestTimeSlot ? dictLabel('TIME_SLOT', normalized.bestTimeSlot) : '全天皆宜' }}
            </div>
          </div>

          <div class="space-y-0.5">
            <div class="text-muted-foreground">门票信息</div>
            <div class="inline-flex items-center gap-1 font-medium">
              <Ticket class="h-3.5 w-3.5 text-muted-foreground" />
              {{ normalized.ticketInfo || normalized.priceRange || '以现场为准' }}
            </div>
          </div>

          <div class="space-y-0.5">
            <div class="text-muted-foreground">开放时间</div>
            <div class="font-medium">{{ normalized.openHoursStatus || '以现场为准' }}</div>
          </div>

          <div class="space-y-0.5">
            <div class="text-muted-foreground">拥挤度</div>
            <div class="font-medium">
              {{ normalized.crowdLevel ? dictLabel('CROWD_LEVEL', normalized.crowdLevel) : '适中' }}
            </div>
          </div>

          <div class="space-y-0.5">
            <div class="text-muted-foreground">启用状态</div>
            <div class="font-medium">{{ normalized.enabled ? '已启用' : '已停用' }}</div>
          </div>

          <div v-if="normalized.externalRating != null" class="space-y-0.5">
            <div class="text-muted-foreground">高德评分</div>
            <div class="font-medium">{{ Number(normalized.externalRating).toFixed(1) }} 分</div>
          </div>

          <div v-if="normalized.altitudeM != null" class="space-y-0.5">
            <div class="text-muted-foreground">海拔高度</div>
            <div class="font-medium">{{ normalized.altitudeM }} 米</div>
          </div>

          <div v-if="normalized.ticketPriceMin != null || normalized.ticketPriceMax != null" class="space-y-0.5">
            <div class="text-muted-foreground">参考票价区间</div>
            <div class="font-medium">
              {{
                normalized.ticketPriceMin === 0 && (normalized.ticketPriceMax === 0 || normalized.ticketPriceMax == null)
                  ? '免费'
                  : `¥${normalized.ticketPriceMin ?? 0}${normalized.ticketPriceMax != null && normalized.ticketPriceMax !== normalized.ticketPriceMin ? ` ~ ¥${normalized.ticketPriceMax}` : ''}`
              }}
            </div>
          </div>

          <div v-if="normalized.openTimeRange || normalized.lastEntryTime" class="space-y-0.5">
            <div class="text-muted-foreground">标准开放与最晚入园</div>
            <div class="font-medium">
              {{ normalized.openTimeRange || '-' }}{{ normalized.lastEntryTime ? `（最晚 ${normalized.lastEntryTime}）` : '' }}
            </div>
          </div>

          <div v-if="normalized.contactPhone" class="space-y-0.5">
            <div class="text-muted-foreground">景区电话</div>
            <div class="font-mono font-medium">{{ normalized.contactPhone }}</div>
          </div>

          <div v-if="normalized.freePolicy" class="col-span-2 space-y-0.5">
            <div class="text-muted-foreground">免票/优待政策</div>
            <div class="font-medium">{{ normalized.freePolicy }}</div>
          </div>

          <div v-if="normalized.address" class="col-span-2 space-y-0.5">
            <div class="text-muted-foreground">详细地址</div>
            <div class="font-medium">{{ normalized.address }}</div>
          </div>
        </div>
      </section>

      <section
        v-if="normalized.reservationRequired || normalized.bookingLeadDays > 0 || normalized.bookingDifficulty || normalized.bookingChannel"
        class="space-y-2.5"
      >
        <h3 class="text-xs font-semibold uppercase tracking-wider text-muted-foreground">预约规则</h3>
        <div class="grid grid-cols-2 gap-3 rounded-lg border p-3.5 text-xs">
          <div class="space-y-0.5">
            <div class="text-muted-foreground">是否需预约</div>
            <div class="font-medium">{{ normalized.reservationRequired ? '需要提前预约' : '无需预约' }}</div>
          </div>
          <div class="space-y-0.5">
            <div class="text-muted-foreground">提前天数</div>
            <div class="inline-flex items-center gap-1 font-medium">
              <CalendarClock class="h-3.5 w-3.5 text-muted-foreground" />
              {{ normalized.bookingLeadDays > 0 ? `提前 ${normalized.bookingLeadDays} 天` : '当天可约' }}
            </div>
          </div>
          <div v-if="normalized.bookingDifficulty" class="space-y-0.5">
            <div class="text-muted-foreground">预约难度</div>
            <Badge :variant="dictVariant('BOOKING_DIFFICULTY', normalized.bookingDifficulty)">
              {{ dictLabel('BOOKING_DIFFICULTY', normalized.bookingDifficulty) }}
            </Badge>
          </div>
          <div v-if="normalized.bookingChannel" class="col-span-2 space-y-0.5">
            <div class="text-muted-foreground">预约渠道</div>
            <div class="font-medium">{{ normalized.bookingChannel }}</div>
          </div>
        </div>
      </section>

      <section v-if="normalized.tags.length > 0" class="space-y-2">
        <h3 class="text-xs font-semibold uppercase tracking-wider text-muted-foreground">关联标签</h3>
        <div class="flex flex-wrap gap-1.5">
          <Badge v-for="t in normalized.tags" :key="t.tagId" variant="secondary">
            {{ t.tagName }}
            <span v-if="t.effectiveWeight !== undefined && t.effectiveWeight !== null" class="ml-1 opacity-70">
              {{ t.effectiveWeight > 0 ? `+${t.effectiveWeight}` : t.effectiveWeight }}
            </span>
          </Badge>
        </div>
      </section>

      <section class="space-y-2.5">
        <h3 class="text-xs font-semibold uppercase tracking-wider text-muted-foreground">坐标与溯源</h3>
        <div class="grid grid-cols-2 gap-3 rounded-lg border p-3.5 text-xs">
          <div class="space-y-0.5">
            <div class="text-muted-foreground">经纬度 (GCJ-02)</div>
            <div class="inline-flex items-center gap-1 font-mono font-medium">
              <Compass class="h-3.5 w-3.5 text-muted-foreground" />
              {{
                normalized.latitude != null && normalized.longitude != null
                  ? `${Number(normalized.latitude).toFixed(5)}, ${Number(normalized.longitude).toFixed(5)}`
                  : '-'
              }}
            </div>
          </div>
          <div class="space-y-0.5">
            <div class="text-muted-foreground">数据来源</div>
            <div class="font-medium">{{ dictLabel('DATA_SOURCE', normalized.source, '后台维护') }}</div>
          </div>
          <div v-if="normalized.externalId" class="col-span-2 space-y-0.5">
            <div class="text-muted-foreground">外部标识</div>
            <div class="font-mono text-muted-foreground">{{ normalized.externalId }}</div>
          </div>
          <div v-if="normalized.amapPoiId" class="space-y-0.5">
            <div class="text-muted-foreground">高德 POI ID</div>
            <div class="font-mono text-muted-foreground">{{ normalized.amapPoiId }}</div>
          </div>
          <div v-if="normalized.lastVerifiedAt" class="space-y-0.5">
            <div class="text-muted-foreground">最近核验时间</div>
            <div class="text-muted-foreground">{{ normalized.lastVerifiedAt }}</div>
          </div>
          <div v-if="normalized.transitConvenience" class="col-span-2 space-y-0.5">
            <div class="text-muted-foreground">交通便利度</div>
            <div class="font-medium">{{ normalized.transitConvenience }}</div>
          </div>
          <div v-if="normalized.updatedAt" class="col-span-2 space-y-0.5">
            <div class="text-muted-foreground">最近更新</div>
            <div class="text-muted-foreground">{{ normalized.updatedAt }}</div>
          </div>
        </div>
      </section>
    </div>

    <template #footer v-if="normalized && poi">
      <Button variant="outline" size="sm" @click="emit('toggleEnabled', poi)">
        {{ normalized.enabled ? '停用' : '启用' }}
      </Button>
      <Button v-if="allowEdit && isAdminPoi" size="sm" @click="emit('edit', poi)">
        <Pencil class="mr-1.5 h-3.5 w-3.5" />
        编辑景点
      </Button>
      <Button v-else size="sm" variant="secondary" @click="goPoisPage">
        <ExternalLink class="mr-1.5 h-3.5 w-3.5" />
        去景点管理编辑
      </Button>
    </template>
  </Drawer>
</template>
