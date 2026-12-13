<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Image as ImageIcon, MapPin, Flag, Cpu, RefreshCw } from 'lucide-vue-next'
import { adminApi, type SystemCapabilities } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Badge from '@/components/ui/Badge.vue'
import Button from '@/components/ui/Button.vue'

const loading = ref(false)
const caps = ref<SystemCapabilities | null>(null)
const counts = ref({ banners: 0, kb: 0, pendingFeedback: 0, enabledSkills: 0, totalSkills: 0 })

async function load() {
  loading.value = true
  try {
    const [capRes, banners, kb, fb, skills] = await Promise.all([
      adminApi.capabilities(),
      adminApi.listBanners(),
      adminApi.listKbEntries(),
      adminApi.listFeedback('PENDING'),
      adminApi.listSkills()
    ])
    caps.value = capRes
    counts.value = {
      banners: banners.filter((b) => b.enabled).length,
      kb: kb.length,
      pendingFeedback: fb.length,
      enabledSkills: skills.filter((s) => s.enabled).length,
      totalSkills: skills.length
    }
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">概览</h1>
      <Button variant="outline" size="sm" :disabled="loading" @click="load">
        <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': loading }" />
        <span>刷新</span>
      </Button>
    </div>

    <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
      <Card class="p-5">
        <div class="flex items-center justify-between">
          <span class="text-sm text-muted-foreground">在线横幅</span>
          <ImageIcon class="h-4 w-4 text-primary" />
        </div>
        <div class="mt-2 text-3xl font-bold">{{ counts.banners }}</div>
      </Card>

      <Card class="p-5">
        <div class="flex items-center justify-between">
          <span class="text-sm text-muted-foreground">知识库条目</span>
          <MapPin class="h-4 w-4 text-emerald-600" />
        </div>
        <div class="mt-2 text-3xl font-bold">{{ counts.kb }}</div>
      </Card>

      <Card class="p-5">
        <div class="flex items-center justify-between">
          <span class="text-sm text-muted-foreground">待审纠错</span>
          <Flag class="h-4 w-4 text-amber-600" />
        </div>
        <div class="mt-2 text-3xl font-bold">{{ counts.pendingFeedback }}</div>
      </Card>

      <Card class="p-5">
        <div class="flex items-center justify-between">
          <span class="text-sm text-muted-foreground">AI 技能</span>
          <Cpu class="h-4 w-4 text-violet-600" />
        </div>
        <div class="mt-2 text-3xl font-bold">{{ counts.enabledSkills }} / {{ counts.totalSkills }}</div>
      </Card>
    </div>

    <Card v-if="caps" class="p-5">
      <h2 class="mb-4 text-sm font-semibold">服务状态</h2>
      <div class="flex flex-wrap gap-3">
        <Badge :variant="caps.llmEnabled ? 'success' : 'secondary'">
          LLM · {{ caps.llmEnabled ? '已接入' : '未配置' }}
        </Badge>
        <Badge :variant="caps.amapEnabled ? 'success' : 'secondary'">
          高德地图 · {{ caps.amapEnabled ? '已接入' : '未配置' }}
        </Badge>
        <Badge v-if="caps.storageMode" variant="outline">
          存储 · {{ caps.storageMode }}
        </Badge>
      </div>
    </Card>
  </div>
</template>
