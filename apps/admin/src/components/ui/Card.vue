<script setup lang="ts">
import { cn } from '@/lib/utils'

defineProps<{ class?: string }>()
</script>

<template>
  <div :class="cn('rounded-lg border border-slate-200/80 bg-white text-slate-900 shadow-xs', $props.class)">
    <slot />
  </div>
</template>
