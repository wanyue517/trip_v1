<script setup lang="ts">
import { computed } from 'vue'
import { dictLabel, dictVariant } from '@/lib/dict'

const props = defineProps<{
  dictType: string
  code?: string | null
  fallback?: string
  bordered?: boolean
}>()

const label = computed(() => dictLabel(props.dictType, props.code, props.fallback))

const color = computed(() => {
  const v = dictVariant(props.dictType, props.code)
  switch (v) {
    case 'default':
      return 'blue'
    case 'destructive':
      return 'error'
    case 'secondary':
      return 'cyan'
    default:
      return 'default'
  }
})
</script>

<template>
  <a-tag :color="color" :bordered="bordered !== false" class="m-0">
    {{ label }}
  </a-tag>
</template>
