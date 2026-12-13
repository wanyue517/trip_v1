<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Trash2 } from 'lucide-vue-next'
import { adminApi, type CityAggregateVO } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Input from '@/components/ui/Input.vue'

const route = useRoute()
const router = useRouter()
const data = ref<CityAggregateVO | null>(null)
const tab = ref<'hubs' | 'guides' | 'cost' | 'advisories'>('hubs')

const costForm = ref({
  hotelMin: 220,
  hotelMax: 380,
  foodDailyMin: 100,
  foodDailyMax: 180,
  ticketDailyMin: 60,
  ticketDailyMax: 150,
  localTransitDaily: 35
})

async function load() {
  const id = String(route.params.id)
  const agg = await adminApi.getCityAggregate(id)
  data.value = agg
  costForm.value = {
    hotelMin: agg.costProfile.hotelMin,
    hotelMax: agg.costProfile.hotelMax,
    foodDailyMin: agg.costProfile.foodDailyMin,
    foodDailyMax: agg.costProfile.foodDailyMax,
    ticketDailyMin: agg.costProfile.ticketDailyMin,
    ticketDailyMax: agg.costProfile.ticketDailyMax,
    localTransitDaily: agg.costProfile.localTransitDaily
  }
}

async function saveCost() {
  if (!data.value) return
  await adminApi.importCostProfiles([
    {
      cityName: data.value.city.cityName,
      hotelMin: Number(costForm.value.hotelMin),
      hotelMax: Number(costForm.value.hotelMax),
      foodDailyMin: Number(costForm.value.foodDailyMin),
      foodDailyMax: Number(costForm.value.foodDailyMax),
      ticketDailyMin: Number(costForm.value.ticketDailyMin),
      ticketDailyMax: Number(costForm.value.ticketDailyMax),
      localTransitDaily: Number(costForm.value.localTransitDaily)
    }
  ])
  await load()
}

async function deleteHub(id: number | string) {
  await adminApi.deleteHub(id)
  await load()
}

async function deleteGuide(entryId: string) {
  await adminApi.deleteKbEntry(entryId)
  await load()
}

async function deleteAdv(id: number | string) {
  await adminApi.deleteAdvisory(id)
  await load()
}

onMounted(load)
</script>

<template>
  <div v-if="data" class="space-y-6">
    <div class="flex items-center gap-3">
      <Button variant="outline" size="icon" @click="router.push('/cities')">
        <ArrowLeft class="h-4 w-4" />
      </Button>
      <div>
        <div class="flex items-center gap-2">
          <h1 class="text-2xl font-semibold tracking-tight">{{ data.city.cityName }}</h1>
          <Badge variant="secondary">{{ data.city.province }}</Badge>
          <Badge v-if="data.city.adcode" variant="outline" class="font-mono">{{ data.city.adcode }}</Badge>
        </div>
        <p v-if="data.city.intro" class="text-sm text-muted-foreground">{{ data.city.intro }}</p>
      </div>
    </div>

    <div class="flex flex-wrap gap-2">
      <Button size="sm" :variant="tab === 'hubs' ? 'default' : 'outline'" @click="tab = 'hubs'">
        交通枢纽 ({{ data.hubs.length }})
      </Button>
      <Button size="sm" :variant="tab === 'guides' ? 'default' : 'outline'" @click="tab = 'guides'">
        景点与美食 ({{ data.guides.length }})
      </Button>
      <Button size="sm" :variant="tab === 'cost' ? 'default' : 'outline'" @click="tab = 'cost'">
        预算画像
      </Button>
      <Button size="sm" :variant="tab === 'advisories' ? 'default' : 'outline'" @click="tab = 'advisories'">
        动态预警 ({{ data.advisories.length }})
      </Button>
    </div>

    <Card v-if="tab === 'hubs'" class="overflow-hidden">
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">枢纽</th>
            <th class="px-4 py-3 font-medium">类型 / 区位</th>
            <th class="px-4 py-3 font-medium">地铁接驳</th>
            <th class="px-4 py-3 font-medium">打车</th>
            <th class="px-4 py-3 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr v-for="h in data.hubs" :key="h.id">
            <td class="px-4 py-3 font-medium">{{ h.hubName }}</td>
            <td class="px-4 py-3">
              <Badge variant="secondary">{{ h.hubType }}</Badge>
              <Badge variant="outline" class="ml-1">{{ h.hubTier }}</Badge>
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">
              {{ h.metroLines ? `${h.metroLines} · ${h.metroMinutes}分/¥${h.metroCost}` : '无直达地铁' }}
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">{{ h.taxiMinutes }}分/¥{{ h.taxiCost }}</td>
            <td class="px-4 py-3 text-right">
              <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" @click="deleteHub(h.id)">
                <Trash2 class="h-3.5 w-3.5" />
              </Button>
            </td>
          </tr>
          <tr v-if="data.hubs.length === 0">
            <td colspan="5" class="px-4 py-8 text-center text-sm text-muted-foreground">暂无交通枢纽</td>
          </tr>
        </tbody>
      </table>
    </Card>

    <Card v-else-if="tab === 'guides'" class="overflow-hidden">
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">分类</th>
            <th class="px-4 py-3 font-medium">名称</th>
            <th class="px-4 py-3 font-medium">门票 / 开放时间</th>
            <th class="px-4 py-3 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr v-for="g in data.guides" :key="g.entryId">
            <td class="px-4 py-3"><Badge variant="secondary">{{ g.category }}</Badge></td>
            <td class="px-4 py-3 font-medium">{{ g.title }}</td>
            <td class="px-4 py-3 text-xs text-muted-foreground">
              {{ [g.ticketInfo, g.openHoursStatus].filter(Boolean).join(' · ') || '-' }}
            </td>
            <td class="px-4 py-3 text-right">
              <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" @click="deleteGuide(g.entryId)">
                <Trash2 class="h-3.5 w-3.5" />
              </Button>
            </td>
          </tr>
          <tr v-if="data.guides.length === 0">
            <td colspan="4" class="px-4 py-8 text-center text-sm text-muted-foreground">暂无景点或美食条目</td>
          </tr>
        </tbody>
      </table>
    </Card>

    <Card v-else-if="tab === 'cost'" class="p-5">
      <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">住宿下限/晚</label>
          <Input v-model="costForm.hotelMin" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">住宿上限/晚</label>
          <Input v-model="costForm.hotelMax" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">餐饮下限/天</label>
          <Input v-model="costForm.foodDailyMin" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">餐饮上限/天</label>
          <Input v-model="costForm.foodDailyMax" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">门票下限/天</label>
          <Input v-model="costForm.ticketDailyMin" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">门票上限/天</label>
          <Input v-model="costForm.ticketDailyMax" type="number" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">市内交通/天</label>
          <Input v-model="costForm.localTransitDaily" type="number" />
        </div>
      </div>
      <div class="mt-4 flex justify-end">
        <Button @click="saveCost">保存预算画像</Button>
      </div>
    </Card>

    <div v-else class="space-y-3">
      <Card v-for="a in data.advisories" :key="a.id" class="flex items-center justify-between p-4">
        <div>
          <div class="flex items-center gap-2">
            <span class="font-semibold">{{ a.targetName }}</span>
            <Badge variant="destructive">-{{ a.scorePenalty }}分</Badge>
            <Badge variant="outline">{{ a.validFrom }} ~ {{ a.validUntil }}</Badge>
          </div>
          <p class="mt-1 text-sm text-muted-foreground">{{ a.summary }}</p>
        </div>
        <Button variant="ghost" size="icon" class="text-destructive" @click="deleteAdv(a.id)">
          <Trash2 class="h-4 w-4" />
        </Button>
      </Card>
      <Card v-if="data.advisories.length === 0" class="p-8 text-center text-sm text-muted-foreground">
        暂无动态预警
      </Card>
    </div>
  </div>
</template>
