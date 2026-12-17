<script setup lang="ts">
import { computed } from 'vue'
import { ChevronLeft, ChevronRight, ChevronsLeft, ChevronsRight } from 'lucide-vue-next'
import Button from './Button.vue'
import Select from './Select.vue'

const props = withDefaults(
  defineProps<{
    total: number
    page: number
    pageSize: number
    pageSizes?: number[]
  }>(),
  {
    pageSizes: () => [12, 20, 50, 100]
  }
)

const emit = defineEmits<{
  (e: 'update:page', value: number): void
  (e: 'update:pageSize', value: number): void
}>()

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)))
const startIdx = computed(() => (props.total === 0 ? 0 : (props.page - 1) * props.pageSize + 1))
const endIdx = computed(() => Math.min(props.total, props.page * props.pageSize))

function go(p: number) {
  const clamped = Math.max(1, Math.min(totalPages.value, p))
  if (clamped !== props.page) emit('update:page', clamped)
}

const pageSizeOptions = computed(() =>
  props.pageSizes.map((s) => ({ value: String(s), label: `${s} 条` }))
)

function onSizeChange(val: string) {
  const next = Number(val)
  emit('update:pageSize', next)
  emit('update:page', 1)
}
</script>

<template>
  <div class="flex flex-wrap items-center justify-between gap-3 border-t bg-card px-4 py-3 text-xs text-muted-foreground">
    <div class="flex items-center gap-3 whitespace-nowrap">
      <span>共 <strong class="font-semibold text-foreground">{{ total }}</strong> 条，显示 {{ startIdx }}–{{ endIdx }}</span>
      <label class="flex items-center gap-1.5">
        <span>每页</span>
        <Select
          :model-value="String(pageSize)"
          :options="pageSizeOptions"
          size="sm"
          class="min-w-[84px]"
          @update:model-value="onSizeChange"
        />
      </label>
    </div>

    <div class="flex items-center gap-1 whitespace-nowrap">
      <Button size="icon" variant="outline" class="h-7 w-7" :disabled="page <= 1" @click="go(1)">
        <ChevronsLeft class="h-3.5 w-3.5" />
      </Button>
      <Button size="icon" variant="outline" class="h-7 w-7" :disabled="page <= 1" @click="go(page - 1)">
        <ChevronLeft class="h-3.5 w-3.5" />
      </Button>
      <span class="px-2.5 font-mono text-xs text-foreground">
        {{ page }} / {{ totalPages }}
      </span>
      <Button size="icon" variant="outline" class="h-7 w-7" :disabled="page >= totalPages" @click="go(page + 1)">
        <ChevronRight class="h-3.5 w-3.5" />
      </Button>
      <Button size="icon" variant="outline" class="h-7 w-7" :disabled="page >= totalPages" @click="go(totalPages)">
        <ChevronsRight class="h-3.5 w-3.5" />
      </Button>
    </div>
  </div>
</template>
