<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Plus, Trash2 } from 'lucide-vue-next'
import { adminApi, type AdminThemeRow, type CityProfileItem } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'

const rows = ref<AdminThemeRow[]>([])
const allCities = ref<CityProfileItem[]>([])
const loading = ref(false)
const showCreate = ref(false)
const form = ref({
  themeCode: '',
  themeName: '',
  subtitle: '',
  minMatchCount: 2,
  priority: 20,
  accentColor: '#2865DA',
  illustrationUrl: '',
  selectedCityIds: [] as Array<number | string>
})

const cityNameById = (id: number | string) =>
  allCities.value.find((c) => String(c.id) === String(id))?.cityName || String(id)

async function load() {
  loading.value = true
  try {
    const [t, c] = await Promise.all([adminApi.listThemes(), adminApi.listCities()])
    rows.value = t
    allCities.value = c
  } finally {
    loading.value = false
  }
}

function toggleCity(id: number | string) {
  const exists = form.value.selectedCityIds.some((x) => String(x) === String(id))
  if (exists) {
    form.value.selectedCityIds = form.value.selectedCityIds.filter((x) => String(x) !== String(id))
  } else {
    form.value.selectedCityIds.push(id)
  }
}

async function save() {
  if (!form.value.themeCode.trim() || !form.value.themeName.trim()) return
  await adminApi.saveTheme({
    themeCode: form.value.themeCode.trim(),
    themeName: form.value.themeName.trim(),
    subtitle: form.value.subtitle.trim() || undefined,
    minMatchCount: Number(form.value.minMatchCount) || 2,
    priority: Number(form.value.priority) || 20,
    accentColor: form.value.accentColor || '#2865DA',
    illustrationUrl: form.value.illustrationUrl.trim() || undefined,
    enabled: true,
    cityIds: form.value.selectedCityIds
  })
  showCreate.value = false
  form.value.themeCode = ''
  form.value.themeName = ''
  form.value.subtitle = ''
  form.value.selectedCityIds = []
  await load()
}

async function remove(id: number | string) {
  await adminApi.deleteTheme(id)
  rows.value = rows.value.filter((r) => String(r.theme.id) !== String(id))
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">旅程主题</h1>
      <Button @click="showCreate = !showCreate">
        <Plus class="h-4 w-4" />
        <span>新增主题</span>
      </Button>
    </div>

    <Card v-if="showCreate" class="space-y-4 p-5">
      <div class="grid gap-4 sm:grid-cols-3">
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">主题编码</label>
          <Input v-model="form.themeCode" placeholder="如：JIANGNAN" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">主题名称</label>
          <Input v-model="form.themeName" placeholder="如：江南之旅" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">代表色</label>
          <Input v-model="form.accentColor" />
        </div>
        <div class="space-y-1.5 sm:col-span-2">
          <label class="text-xs font-medium text-muted-foreground">插画 URL（选填）</label>
          <Input v-model="form.illustrationUrl" placeholder="https://..." />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">最少命中城数</label>
          <Input v-model="form.minMatchCount" type="number" />
        </div>
      </div>

      <div class="space-y-1.5">
        <label class="text-xs font-medium text-muted-foreground">关联城市</label>
        <div class="flex flex-wrap gap-1.5">
          <Button
            v-for="c in allCities"
            :key="c.id"
            size="sm"
            :variant="form.selectedCityIds.some((x) => String(x) === String(c.id)) ? 'default' : 'outline'"
            @click="toggleCity(c.id)"
          >
            {{ c.cityName }}
          </Button>
        </div>
      </div>

      <div class="flex justify-end gap-2">
        <Button variant="outline" @click="showCreate = false">取消</Button>
        <Button @click="save">保存</Button>
      </div>
    </Card>

    <a-spin :spinning="loading">
    <div class="grid gap-4 md:grid-cols-2">
      <Card v-for="r in rows" :key="r.theme.id" class="p-4">
        <div class="flex items-start justify-between">
          <div class="space-y-1">
            <div class="flex items-center gap-2">
              <span
                class="h-3 w-3 rounded-full"
                :style="{ backgroundColor: r.theme.accentColor || '#2865DA' }"
              />
              <span class="text-base font-semibold">{{ r.theme.themeName }}</span>
              <Badge variant="outline" class="font-mono text-[11px]">{{ r.theme.themeCode }}</Badge>
              <Badge variant="secondary">≥{{ r.theme.minMatchCount }}城</Badge>
            </div>
            <p v-if="r.theme.subtitle" class="text-xs text-muted-foreground">{{ r.theme.subtitle }}</p>
          </div>
          <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" @click="remove(r.theme.id)">
            <Trash2 class="h-3.5 w-3.5" />
          </Button>
        </div>

        <div class="mt-3 flex flex-wrap gap-1.5">
          <Badge v-for="cid in r.cityIds" :key="cid" variant="secondary">
            {{ cityNameById(cid) }}
          </Badge>
        </div>
      </Card>
    </div>
    </a-spin>
  </div>
</template>
