<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Upload, Trash2, Search } from 'lucide-vue-next'
import { adminApi, type KbGuideEntry } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'

const entries = ref<KbGuideEntry[]>([])
const filterCity = ref('')
const filterCategory = ref('')
const showImport = ref(false)
const jsonInput = ref(
  JSON.stringify(
    [
      {
        cityCode: 'CN-TYN',
        cityName: '太原',
        category: 'SPOT',
        title: '晋祠博物馆',
        summary: '北宋圣母殿与侍女彩塑',
        ticketInfo: '80元',
        openHoursStatus: '08:30-17:30',
        durationMin: 180,
        recommended: true
      }
    ],
    null,
    2
  )
)
const importError = ref('')

async function load() {
  entries.value = await adminApi.listKbEntries(
    filterCity.value.trim() || undefined,
    filterCategory.value || undefined
  )
}

async function importJson() {
  importError.value = ''
  try {
    const parsed = JSON.parse(jsonInput.value)
    const list = Array.isArray(parsed) ? parsed : [parsed]
    await adminApi.importKbEntries(list)
    showImport.value = false
    await load()
  } catch (e) {
    importError.value = e instanceof Error ? e.message : '导入失败'
  }
}

async function remove(id: string) {
  await adminApi.deleteKbEntry(id)
  entries.value = entries.value.filter((item) => item.entryId !== id)
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">城市知识库</h1>
      <Button @click="showImport = !showImport">
        <Upload class="h-4 w-4" />
        <span>批量导入</span>
      </Button>
    </div>

    <Card v-if="showImport" class="space-y-3 p-5">
      <textarea
        v-model="jsonInput"
        rows="8"
        class="w-full rounded-md border border-input bg-card p-3 font-mono text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      />
      <p v-if="importError" class="text-xs text-destructive">{{ importError }}</p>
      <div class="flex justify-end gap-2">
        <Button variant="outline" @click="showImport = false">取消</Button>
        <Button @click="importJson">确认导入</Button>
      </div>
    </Card>

    <div class="flex flex-wrap items-center gap-2">
      <Input v-model="filterCity" placeholder="城市编码 (如 CN-TYN)" class="w-48" />
      <select
        v-model="filterCategory"
        class="h-9 rounded-md border border-input bg-card px-3 text-sm"
      >
        <option value="">全部分类</option>
        <option value="SPOT">景点</option>
        <option value="FOOD">美食</option>
        <option value="REST">休闲</option>
        <option value="HOTEL_ZONE">住宿片区</option>
      </select>
      <Button variant="secondary" @click="load">
        <Search class="h-4 w-4" />
        <span>筛选</span>
      </Button>
    </div>

    <Card class="overflow-hidden">
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">城市</th>
            <th class="px-4 py-3 font-medium">分类</th>
            <th class="px-4 py-3 font-medium">名称</th>
            <th class="px-4 py-3 font-medium">营业 / 票价</th>
            <th class="px-4 py-3 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr v-for="item in entries" :key="item.entryId" class="hover:bg-muted/30">
            <td class="px-4 py-3 font-medium">{{ item.cityName }}</td>
            <td class="px-4 py-3">
              <Badge variant="secondary">{{ item.category }}</Badge>
            </td>
            <td class="px-4 py-3">
              <div class="font-medium">{{ item.title }}</div>
              <div v-if="item.summary" class="text-xs text-muted-foreground">{{ item.summary }}</div>
            </td>
            <td class="px-4 py-3 text-xs text-muted-foreground">
              {{ [item.ticketInfo, item.openHoursStatus].filter(Boolean).join(' · ') || '-' }}
            </td>
            <td class="px-4 py-3 text-right">
              <Button variant="ghost" size="icon" class="h-8 w-8 text-destructive" @click="remove(item.entryId)">
                <Trash2 class="h-3.5 w-3.5" />
              </Button>
            </td>
          </tr>
          <tr v-if="entries.length === 0">
            <td colspan="5" class="px-4 py-10 text-center text-sm text-muted-foreground">暂无数据</td>
          </tr>
        </tbody>
      </table>
    </Card>
  </div>
</template>
