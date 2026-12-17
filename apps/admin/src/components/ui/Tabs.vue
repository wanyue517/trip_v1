<script setup lang="ts">
import { cn } from '@/lib/utils'

export interface TabItem {
  value: string
  label: string
  count?: number
}

defineProps<{
  modelValue: string
  items: TabItem[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()
</script>

<template>
  <div class="inline-flex flex-wrap items-center gap-1 rounded-lg bg-muted p-1">
    <button
      v-for="item in items"
      :key="item.value"
      type="button"
      :class="
        cn(
          'inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-sm font-medium transition-all',
          modelValue === item.value
            ? 'bg-background text-foreground shadow-sm'
            : 'text-muted-foreground hover:text-foreground'
        )
      "
      @click="emit('update:modelValue', item.value)"
    >
      <span>{{ item.label }}</span>
      <span
        v-if="item.count !== undefined"
        :class="
          cn(
            'rounded-full px-1.5 py-0.5 text-[11px] leading-none',
            modelValue === item.value ? 'bg-primary/10 text-primary' : 'bg-background/60 text-muted-foreground'
          )
        "
      >
        {{ item.count }}
      </span>
    </button>
  </div>
</template>
