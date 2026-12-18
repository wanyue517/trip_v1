<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Plus, Trash2, Upload, Eye } from 'lucide-vue-next'
import { adminApi, type CityCostProfileItem, type DynamicAdvisoryItem } from '@/lib/api'
import { dictLabel } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'
import Select from '@/components/ui/Select.vue'
import Pagination from '@/components/ui/Pagination.vue'
import Drawer from '@/components/ui/Drawer.vue'
import Tabs from '@/components/ui/Tabs.vue'

const tab = ref<'advisories' | 'costs'>('advisories')
const loading = ref(false)
const advisories = ref<DynamicAdvisoryItem[]>([])
const costProfiles = ref<CityCostProfileItem[]>([])
const costPage = ref(1)
const costPageSize = ref(20)
const pagedCosts = computed(() => {
  const start = (costPage.value - 1) * costPageSize.value
  return costProfiles.value.slice(start, start + costPageSize.value)
})
const advTypeOptions = [
  { value: 'RENOVATION', label: '改造封控' },
  { value: 'CLOSED_TEMP', label: '临时闭园' },
  { value: 'WEATHER_ALERT', label: '天气预警' },
  { value: 'CROWD_SURGE', label: '客流拥堵' }
]
const selectedAdv = ref<DynamicAdvisoryItem | null>(null)
const advDrawerOpen = ref(false)
function openAdv(a: DynamicAdvisoryItem) {
  selectedAdv.value = a
  advDrawerOpen.value = true
}

const showCreateAdv = ref(false)
const advForm = ref({
  targetType: 'POI',
  cityName: '',
  targetName: '',
  advisoryType: 'RENOVATION',
  severity: 'HIGH',
  scorePenalty: 35,
  summary: '',
  validFrom: new Date().toISOString().slice(0, 10),
  validUntil: new Date(Date.now() + 90 * 86400_000).toISOString().slice(0, 10)
})

const showImportCost = ref(false)
const costJson = ref(
  JSON.stringify(
    [
      {
        cityName: '威海',
        hotelMin: 180,
        hotelMax: 320,
        foodDailyMin: 90,
        foodDailyMax: 150,
        ticketDailyMin: 20,
        ticketDailyMax: 60,
        localTransitDaily: 25
      }
    ],
    null,
    2
  )
)
const importError = ref('')

const advTypeLabel: Record<string, string> = {
  RENOVATION: '改造封控',
  CLOSED_TEMP: '临时闭园',
  WEATHER_ALERT: '天气预警',
  CROWD_SURGE: '客流拥堵'
}

async function load() {
  loading.value = true
  try {
    const [a, c] = await Promise.all([adminApi.listAdvisories(), adminApi.listCostProfiles()])
    advisories.value = a
    costProfiles.value = c
  } finally {
    loading.value = false
  }
}

async function createAdv() {
  if (!advForm.value.cityName.trim() || !advForm.value.targetName.trim() || !advForm.value.summary.trim()) return
  await adminApi.createAdvisory({
    ...advForm.value,
    scorePenalty: Number(advForm.value.scorePenalty) || 25
  })
  showCreateAdv.value = false
  advForm.value.cityName = ''
  advForm.value.targetName = ''
  advForm.value.summary = ''
  await load()
}

async function removeAdv(id: number | string) {
  await adminApi.deleteAdvisory(id)
  advisories.value = advisories.value.filter((i) => i.id !== id)
}

async function importCosts() {
  importError.value = ''
  try {
    const parsed = JSON.parse(costJson.value)
    const list = Array.isArray(parsed) ? parsed : [parsed]
    await adminApi.importCostProfiles(list)
    showImportCost.value = false
    await load()
  } catch (e) {
    importError.value = e instanceof Error ? e.message : '导入失败'
  }
}

async function removeCost(id: number | string) {
  await adminApi.deleteCostProfile(id)
  costProfiles.value = costProfiles.value.filter((i) => i.id !== id)
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <a-card size="small" :body-style="{ padding: '4px 16px' }">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <Tabs
          :model-value="tab"
          :items="[
            { value: 'advisories', label: '动态预警', count: advisories.length },
            { value: 'costs', label: '城市预算画像', count: costProfiles.length }
          ]"
          @update:model-value="(v) => (tab = v as 'advisories' | 'costs')"
        />

        <Button v-if="tab === 'advisories'" @click="showCreateAdv = !showCreateAdv">
          <Plus class="h-4 w-4" />
          <span>新增预警</span>
        </Button>
        <Button v-else @click="showImportCost = !showImportCost">
          <Upload class="h-4 w-4" />
          <span>导入预算</span>
        </Button>
      </div>
    </a-card>

    <template v-if="tab === 'advisories'">
      <Card v-if="showCreateAdv" class="p-5">
        <div class="grid gap-4 sm:grid-cols-3">
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">城市</label>
            <Input v-model="advForm.cityName" placeholder="如：大同" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">受影响对象</label>
            <Input v-model="advForm.targetName" placeholder="如：大同古城" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">类型</label>
            <Select v-model="advForm.advisoryType" :options="advTypeOptions" class="w-full" />
          </div>
          <div class="space-y-1.5 sm:col-span-2">
            <label class="text-xs font-medium text-muted-foreground">摘要</label>
            <Input v-model="advForm.summary" placeholder="如：部分区域封城改造" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">降权分值</label>
            <Input v-model="advForm.scorePenalty" type="number" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">生效日期</label>
            <Input v-model="advForm.validFrom" type="date" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">失效日期</label>
            <Input v-model="advForm.validUntil" type="date" />
          </div>
        </div>
        <div class="mt-4 flex justify-end gap-2">
          <Button variant="outline" @click="showCreateAdv = false">取消</Button>
          <Button @click="createAdv">保存</Button>
        </div>
      </Card>

      <div class="space-y-3">
        <Card
          v-for="a in advisories"
          :key="a.id"
          class="flex cursor-pointer items-center justify-between gap-4 p-4 transition-colors hover:border-primary/40"
          @click="openAdv(a)"
        >
          <div class="space-y-1">
            <div class="flex items-center gap-2">
              <span class="font-semibold">{{ a.cityName }} · {{ a.targetName }}</span>
              <Badge variant="destructive">{{ advTypeLabel[a.advisoryType] || dictLabel('ADVISORY_TYPE', a.advisoryType) }}</Badge>
              <Badge variant="warning">-{{ a.scorePenalty }}分</Badge>
              <Badge variant="outline">{{ a.validFrom }} ~ {{ a.validUntil }}</Badge>
            </div>
            <p class="text-sm text-muted-foreground">{{ a.summary }}</p>
          </div>
          <div class="flex items-center gap-1" @click.stop>
            <Button variant="ghost" size="icon" class="h-8 w-8" @click="openAdv(a)">
              <Eye class="h-4 w-4" />
            </Button>
            <Button variant="ghost" size="icon" class="text-destructive" @click="removeAdv(a.id)">
              <Trash2 class="h-4 w-4" />
            </Button>
          </div>
        </Card>
        <Card v-if="advisories.length === 0" class="p-10 text-center text-sm text-muted-foreground">
          暂无生效预警
        </Card>
      </div>
    </template>

    <template v-else>
      <Card v-if="showImportCost" class="space-y-3 p-5">
        <textarea
          v-model="costJson"
          rows="8"
          class="w-full rounded-md border border-input bg-card p-3 font-mono text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
        />
        <p v-if="importError" class="text-xs text-destructive">{{ importError }}</p>
        <div class="flex justify-end gap-2">
          <Button variant="outline" @click="showImportCost = false">取消</Button>
          <Button @click="importCosts">确认导入</Button>
        </div>
      </Card>

      <Card class="overflow-hidden">
        <table class="w-full text-left text-sm">
          <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
            <tr>
              <th class="px-4 py-3 font-medium">城市</th>
              <th class="px-4 py-3 font-medium">住宿/晚</th>
              <th class="px-4 py-3 font-medium">餐饮/天</th>
              <th class="px-4 py-3 font-medium">门票/天</th>
              <th class="px-4 py-3 font-medium">样本来源</th>
              <th class="px-4 py-3 text-right font-medium">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y">
            <tr v-for="c in pagedCosts" :key="c.id" class="hover:bg-muted/30">
              <td class="px-4 py-3 font-medium">{{ c.cityName }}</td>
              <td class="px-4 py-3">¥{{ c.hotelMin }} - ¥{{ c.hotelMax }}</td>
              <td class="px-4 py-3">¥{{ c.foodDailyMin }} - ¥{{ c.foodDailyMax }}</td>
              <td class="px-4 py-3">¥{{ c.ticketDailyMin }} - ¥{{ c.ticketDailyMax }}</td>
              <td class="px-4 py-3">
                <Badge variant="secondary">{{ dictLabel('DATA_SOURCE', c.source) }} ({{ c.sampleCount }})</Badge>
              </td>
              <td class="px-4 py-3 text-right">
                <Button variant="ghost" size="icon" class="h-8 w-8 text-destructive" @click="removeCost(c.id)">
                  <Trash2 class="h-3.5 w-3.5" />
                </Button>
              </td>
            </tr>
            <tr v-if="!loading && pagedCosts.length === 0">
              <td colspan="6" class="px-4 py-10 text-center text-sm text-muted-foreground">暂无城市预算画像</td>
            </tr>
          </tbody>
        </table>
        <Pagination
          v-if="costProfiles.length > 0"
          :total="costProfiles.length"
          :page="costPage"
          :page-size="costPageSize"
          @update:page="costPage = $event"
          @update:page-size="costPageSize = $event"
        />
      </Card>
    </template>

    <Drawer
      v-model:open="advDrawerOpen"
      :title="selectedAdv ? `${selectedAdv.cityName} · ${selectedAdv.targetName}` : '预警详情'"
      subtitle="动态风控预警"
      width-class="max-w-md"
    >
      <template #badges v-if="selectedAdv">
        <Badge variant="destructive">{{ advTypeLabel[selectedAdv.advisoryType] || dictLabel('ADVISORY_TYPE', selectedAdv.advisoryType) }}</Badge>
        <Badge variant="outline">{{ dictLabel('SEVERITY', selectedAdv.severity) }}</Badge>
        <Badge variant="warning">-{{ selectedAdv.scorePenalty }}分</Badge>
      </template>
      <div v-if="selectedAdv" class="space-y-4 text-sm">
        <div class="rounded-lg border bg-muted/20 p-3.5 leading-relaxed">{{ selectedAdv.summary }}</div>
        <div class="grid grid-cols-2 gap-3 rounded-lg border p-3.5 text-xs">
          <div><div class="text-muted-foreground">生效日期</div><div class="mt-0.5 font-medium">{{ selectedAdv.validFrom }}</div></div>
          <div><div class="text-muted-foreground">失效日期</div><div class="mt-0.5 font-medium">{{ selectedAdv.validUntil }}</div></div>
          <div><div class="text-muted-foreground">对象类型</div><div class="mt-0.5 font-medium">{{ dictLabel('MODULE_TYPE', selectedAdv.targetType) }}</div></div>
          <div><div class="text-muted-foreground">数据来源</div><div class="mt-0.5 font-medium">{{ dictLabel('DATA_SOURCE', selectedAdv.source) }}</div></div>
        </div>
      </div>
      <template #footer v-if="selectedAdv">
        <Button variant="destructive" size="sm" @click="removeAdv(selectedAdv.id); advDrawerOpen = false">删除预警</Button>
      </template>
    </Drawer>
  </div>
</template>
