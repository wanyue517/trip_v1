<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Plus, Trash2 } from 'lucide-vue-next'
import { adminApi, type HomeBanner } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import ImageUploadField from '@/components/ImageUploadField.vue'
import Switch from '@/components/ui/Switch.vue'
import Badge from '@/components/ui/Badge.vue'

const banners = ref<HomeBanner[]>([])
const loading = ref(false)
const showCreate = ref(false)
const saving = ref(false)
const form = ref({
  title: '',
  subtitle: '',
  imageUrl: '',
  gradientStart: '#1D63ED',
  gradientEnd: '#0D7A68',
  actionPrompt: '',
  sortOrder: 10
})

async function load() {
  loading.value = true
  try {
    banners.value = await adminApi.listBanners()
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!form.value.title.trim() || !form.value.actionPrompt.trim()) return
  saving.value = true
  try {
    await adminApi.createBanner({
      ...form.value,
      sortOrder: Number(form.value.sortOrder) || 10,
      enabled: true
    })
    form.value = {
      title: '',
      subtitle: '',
      imageUrl: '',
      gradientStart: '#1D63ED',
      gradientEnd: '#0D7A68',
      actionPrompt: '',
      sortOrder: 10
    }
    showCreate.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function toggleEnabled(b: HomeBanner, next: boolean) {
  await adminApi.updateBanner(b.id, { enabled: next })
  b.enabled = next
}

async function remove(id: number | string) {
  await adminApi.deleteBanner(id)
  banners.value = banners.value.filter((b) => b.id !== id)
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">首页横幅</h1>
      <Button @click="showCreate = !showCreate">
        <Plus class="h-4 w-4" />
        <span>新建横幅</span>
      </Button>
    </div>

    <Card v-if="showCreate" class="p-5">
      <div class="grid gap-4 sm:grid-cols-2">
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">标题</label>
          <Input v-model="form.title" placeholder="如：晋韵古建7日游" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">副标题</label>
          <Input v-model="form.subtitle" placeholder="如：太原 · 平遥 · 大同" />
        </div>
        <div class="space-y-1.5 sm:col-span-2">
          <label class="text-xs font-medium text-muted-foreground">触发指令</label>
          <Input v-model="form.actionPrompt" placeholder="如：帮我规划山西古建7日游" />
        </div>
        <div class="space-y-1.5">
          <label class="text-xs font-medium text-muted-foreground">背景图</label>
          <ImageUploadField v-model="form.imageUrl" />
        </div>
        <div class="grid grid-cols-3 gap-2">
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">渐变起</label>
            <Input v-model="form.gradientStart" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">渐变止</label>
            <Input v-model="form.gradientEnd" />
          </div>
          <div class="space-y-1.5">
            <label class="text-xs font-medium text-muted-foreground">排序</label>
            <Input v-model="form.sortOrder" type="number" />
          </div>
        </div>
      </div>

      <div class="mt-4 flex justify-end gap-2">
        <Button variant="outline" @click="showCreate = false">取消</Button>
        <Button :disabled="saving" @click="create">保存</Button>
      </div>
    </Card>

    <a-spin :spinning="loading">
    <div class="grid gap-4 md:grid-cols-2">
      <Card v-for="b in banners" :key="b.id" class="overflow-hidden">
        <div
          class="flex h-28 flex-col justify-between p-4 text-white"
          :style="{
            background: `linear-gradient(135deg, ${b.gradientStart || '#1D63ED'}, ${b.gradientEnd || '#0D7A68'})`
          }"
        >
          <div class="flex items-start justify-between">
            <Badge class="bg-white/20 text-white border-0">#{{ b.sortOrder }}</Badge>
            <Switch :checked="b.enabled" @update:checked="toggleEnabled(b, $event)" />
          </div>
          <div>
            <div class="text-base font-bold">{{ b.title }}</div>
            <div v-if="b.subtitle" class="text-xs opacity-90">{{ b.subtitle }}</div>
          </div>
        </div>

        <div class="flex items-center justify-between px-4 py-3 text-xs">
          <span class="truncate text-muted-foreground">{{ b.actionPrompt }}</span>
          <Button variant="ghost" size="icon" class="h-7 w-7 text-destructive" @click="remove(b.id)">
            <Trash2 class="h-3.5 w-3.5" />
          </Button>
        </div>
      </Card>
    </div>
    </a-spin>
  </div>
</template>
