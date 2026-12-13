<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Check, X } from 'lucide-vue-next'
import { adminApi, type KbFeedbackItem } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'

const items = ref<KbFeedbackItem[]>([])
const filterStatus = ref<'PENDING' | 'RESOLVED' | 'IGNORED' | ''>('PENDING')

const typeMap: Record<string, string> = {
  CLOSED: '已停业',
  HOURS_WRONG: '闭馆/时间有误',
  PITFALL: '踩坑提醒',
  LOCATION_WRONG: '地址有误',
  OTHER: '其他'
}

async function load() {
  items.value = await adminApi.listFeedback(filterStatus.value || undefined)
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

    <div class="space-y-3">
      <Card v-for="item in items" :key="item.id" class="flex items-center justify-between gap-4 p-4">
        <div class="space-y-1">
          <div class="flex items-center gap-2">
            <span class="font-semibold">{{ item.cityName }} · {{ item.poiTitle }}</span>
            <Badge variant="warning">{{ typeMap[item.feedbackType] || item.feedbackType }}</Badge>
            <Badge
              :variant="
                item.status === 'RESOLVED'
                  ? 'success'
                  : item.status === 'IGNORED'
                    ? 'secondary'
                    : 'outline'
              "
            >
              {{ item.status }}
            </Badge>
          </div>
          <p v-if="item.detail" class="text-sm text-muted-foreground">{{ item.detail }}</p>
        </div>

        <div v-if="item.status === 'PENDING'" class="flex shrink-0 gap-2">
          <Button size="sm" @click="review(item, 'RESOLVED')">
            <Check class="h-3.5 w-3.5" />
            <span>采纳</span>
          </Button>
          <Button size="sm" variant="outline" @click="review(item, 'IGNORED')">
            <X class="h-3.5 w-3.5" />
            <span>忽略</span>
          </Button>
        </div>
      </Card>

      <Card v-if="items.length === 0" class="p-10 text-center text-sm text-muted-foreground">
        暂无纠错记录
      </Card>
    </div>
  </div>
</template>
