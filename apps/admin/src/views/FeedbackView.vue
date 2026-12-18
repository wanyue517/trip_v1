<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Check, X, Eye } from 'lucide-vue-next'
import { adminApi, type KbFeedbackItem } from '@/lib/api'
import { dictLabel, dictVariant } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Drawer from '@/components/ui/Drawer.vue'

const items = ref<KbFeedbackItem[]>([])
const loading = ref(false)
const filterStatus = ref<'PENDING' | 'RESOLVED' | 'IGNORED' | ''>('PENDING')
const selected = ref<KbFeedbackItem | null>(null)
const drawerOpen = ref(false)

function openDetail(item: KbFeedbackItem) {
  selected.value = item
  drawerOpen.value = true
}

const typeMap: Record<string, string> = {
  CLOSED: '已停业',
  HOURS_WRONG: '闭馆/时间有误',
  PITFALL: '踩坑提醒',
  LOCATION_WRONG: '地址有误',
  OTHER: '其他'
}

async function load() {
  loading.value = true
  try {
    items.value = await adminApi.listFeedback(filterStatus.value || undefined)
  } finally {
    loading.value = false
  }
}

async function review(item: KbFeedbackItem, status: 'RESOLVED' | 'IGNORED') {
  await adminApi.reviewFeedback(item.id, status)
  await load()
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <h1 class="text-2xl font-semibold tracking-tight">用户纠错</h1>
      <div class="flex gap-1.5">
        <Button
          v-for="tab in [
            { value: 'PENDING', label: '待处理' },
            { value: 'RESOLVED', label: '已采纳' },
            { value: 'IGNORED', label: '已忽略' },
            { value: '', label: '全部' }
          ] as const"
          :key="tab.value"
          size="sm"
          :variant="filterStatus === tab.value ? 'default' : 'outline'"
          @click="filterStatus = tab.value; load()"
        >
          {{ tab.label }}
        </Button>
      </div>
    </div>

    <a-spin :spinning="loading">
    <div class="space-y-3">
      <Card
        v-for="item in items"
        :key="item.id"
        class="flex cursor-pointer items-center justify-between gap-4 p-4 transition-colors hover:border-primary/40"
        @click="openDetail(item)"
      >
        <div class="space-y-1">
          <div class="flex items-center gap-2">
            <span class="font-semibold">{{ item.cityName }} · {{ item.poiTitle }}</span>
            <Badge variant="warning">{{ typeMap[item.feedbackType] || dictLabel('FEEDBACK_TYPE', item.feedbackType) }}</Badge>
            <Badge
              :variant="
                item.status === 'RESOLVED'
                  ? 'success'
                  : item.status === 'IGNORED'
                    ? 'secondary'
                    : 'outline'
              "
            >
              {{ dictLabel('REVIEW_STATUS', item.status) }}
            </Badge>
          </div>
          <p v-if="item.detail" class="text-sm text-muted-foreground">{{ item.detail }}</p>
        </div>

        <div class="flex shrink-0 items-center gap-2" @click.stop>
          <Button variant="ghost" size="icon" class="h-8 w-8" @click="openDetail(item)">
            <Eye class="h-3.5 w-3.5" />
          </Button>
          <template v-if="item.status === 'PENDING'">
            <Button size="sm" @click="review(item, 'RESOLVED')">
              <Check class="h-3.5 w-3.5" />
              <span>采纳</span>
            </Button>
            <Button size="sm" variant="outline" @click="review(item, 'IGNORED')">
              <X class="h-3.5 w-3.5" />
              <span>忽略</span>
            </Button>
          </template>
        </div>
      </Card>

      <Card v-if="!loading && items.length === 0" class="p-10 text-center text-sm text-muted-foreground">
        暂无纠错记录
      </Card>
    </div>
    </a-spin>

    <Drawer
      v-model:open="drawerOpen"
      :title="selected ? `${selected.cityName} · ${selected.poiTitle}` : '纠错详情'"
      subtitle="用户反馈详情"
      width-class="max-w-md"
    >
      <template #badges v-if="selected">
        <Badge variant="warning">{{ typeMap[selected.feedbackType] || dictLabel('FEEDBACK_TYPE', selected.feedbackType) }}</Badge>
        <Badge :variant="dictVariant('REVIEW_STATUS', selected.status)">{{ dictLabel('REVIEW_STATUS', selected.status) }}</Badge>
      </template>
      <div v-if="selected" class="space-y-4 text-sm">
        <div class="rounded-lg border bg-muted/20 p-3.5 leading-relaxed">{{ selected.detail || '无补充说明' }}</div>
        <div class="grid grid-cols-2 gap-3 rounded-lg border p-3.5 text-xs">
          <div><div class="text-muted-foreground">城市</div><div class="mt-0.5 font-medium">{{ selected.cityName }}</div></div>
          <div><div class="text-muted-foreground">景点</div><div class="mt-0.5 font-medium">{{ selected.poiTitle }}</div></div>
          <div><div class="text-muted-foreground">提交时间</div><div class="mt-0.5 text-muted-foreground">{{ selected.createdAt || '-' }}</div></div>
          <div><div class="text-muted-foreground">处理时间</div><div class="mt-0.5 text-muted-foreground">{{ selected.resolvedAt || '-' }}</div></div>
        </div>
      </div>
      <template #footer v-if="selected && selected.status === 'PENDING'">
        <Button variant="outline" size="sm" @click="review(selected, 'IGNORED'); drawerOpen = false">忽略</Button>
        <Button size="sm" @click="review(selected, 'RESOLVED'); drawerOpen = false">采纳</Button>
      </template>
    </Drawer>
  </div>
</template>
