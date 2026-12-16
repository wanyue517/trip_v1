<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Route, MapPin, RefreshCw } from 'lucide-vue-next'
import { automationApi, type ClassicRouteItem, type ScenicAnchorItem } from '@/lib/api'
import { dictLabel, dictVariant, loadSystemDicts } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Badge from '@/components/ui/Badge.vue'
import Button from '@/components/ui/Button.vue'
import Tabs from '@/components/ui/Tabs.vue'
import Input from '@/components/ui/Input.vue'

const activeTab = ref('ROUTES')
const routes = ref<ClassicRouteItem[]>([])
const anchors = ref<ScenicAnchorItem[]>([])
const search = ref('')
const loading = ref(false)

interface StopNode {
  nodeType: string
  name: string
  parentCity?: string
}

async function loadData() {
  loading.value = true
  try {
    const [r, a] = await Promise.all([automationApi.listClassicRoutes(), automationApi.listScenicAnchors()])
    routes.value = r
    anchors.value = a
  } finally {
    loading.value = false
  }
}

const filteredRoutes = computed(() => {
  const q = search.value.trim()
  if (!q) return routes.value
  return routes.value.filter(
    (r) => r.title.includes(q) || r.originCity.includes(q) || r.regionTag.includes(q) || (r.summary || '').includes(q)
  )
})

const filteredAnchors = computed(() => {
  const q = search.value.trim()
  const list = q
    ? anchors.value.filter((a) => a.anchorName.includes(q) || a.cityName.includes(q) || a.title.includes(q))
    : anchors.value
  return list.slice(0, 120)
})

function parseNodes(raw: string): StopNode[] {
  try {
    return JSON.parse(raw)
  } catch {
    return []
  }
}

onMounted(() => {
  loadSystemDicts()
  loadData()
})
</script>

<template>
  <div class="space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <Tabs
        v-model="activeTab"
        :items="[
          { value: 'ROUTES', label: '经典环线库', count: routes.length },
          { value: 'ANCHORS', label: '独立景区锚点', count: anchors.length }
        ]"
      />
      <div class="flex items-center gap-2">
        <Input v-model="search" placeholder="搜索出发地、环线或景区…" class="w-56" />
        <Button variant="outline" size="sm" :disabled="loading" @click="loadData">
          <RefreshCw class="mr-1.5 h-3.5 w-3.5" :class="loading && 'animate-spin'" />
          刷新
        </Button>
      </div>
    </div>

    <div v-if="activeTab === 'ROUTES'" class="grid gap-4 lg:grid-cols-2">
      <Card v-for="r in filteredRoutes" :key="r.id" class="space-y-3 p-4">
        <div class="flex items-start justify-between gap-2">
          <div>
            <div class="flex items-center gap-2">
              <Route class="h-4 w-4 text-primary" />
              <h3 class="text-sm font-semibold">{{ r.title }}</h3>
              <Badge variant="outline">{{ r.originCity }}出发</Badge>
              <Badge variant="secondary">{{ r.minDays }}–{{ r.maxDays }}天</Badge>
            </div>
            <p class="mt-1 text-xs text-muted-foreground">{{ r.summary }}</p>
          </div>
          <Badge :variant="dictVariant('TRANSPORT_MODE', r.transportMode)">
            {{ dictLabel('TRANSPORT_MODE', r.transportMode) }}
          </Badge>
        </div>

        <div class="flex flex-wrap items-center gap-1.5">
          <span
            v-for="(stop, idx) in parseNodes(r.nodesJson)"
            :key="idx"
            :class="[
              'inline-flex items-center gap-1 rounded-md px-2 py-0.5 text-xs',
              stop.nodeType === 'SCENIC_ANCHOR'
                ? 'border border-emerald-200 bg-emerald-50 text-emerald-800'
                : 'bg-muted text-foreground'
            ]"
          >
            <MapPin v-if="stop.nodeType === 'SCENIC_ANCHOR'" class="h-3 w-3" />
            {{ stop.nodeType === 'SCENIC_ANCHOR' && stop.parentCity ? `${stop.name}(${stop.parentCity})` : stop.name }}
          </span>
        </div>
      </Card>
    </div>

    <Card v-else class="overflow-hidden">
      <div class="grid gap-2 p-4 sm:grid-cols-2 lg:grid-cols-3">
        <div v-for="a in filteredAnchors" :key="a.poiId" class="flex items-center justify-between rounded-lg border px-3 py-2 text-xs">
          <div class="min-w-0">
            <div class="truncate font-semibold">{{ a.anchorName }}</div>
            <div class="truncate text-muted-foreground">{{ a.cityName }} · {{ a.title }}</div>
          </div>
          <Badge variant="outline">{{ dictLabel('NODE_TYPE', 'SCENIC_ANCHOR') }}</Badge>
        </div>
      </div>
    </Card>
  </div>
</template>
