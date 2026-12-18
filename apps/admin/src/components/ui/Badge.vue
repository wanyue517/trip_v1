<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  variant?: 'default' | 'secondary' | 'outline' | 'success' | 'warning' | 'destructive' | null
  class?: string
}>()

const color = computed(() => {
  switch (props.variant) {
    case 'default':
      return 'blue'
    case 'secondary':
      return 'cyan'
    case 'success':
      return 'success'
    case 'warning':
      return 'warning'
    case 'destructive':
      return 'error'
    default:
      return 'default'
  }
})
</script>

<template>
  <a-tag :color="color" :class="['!m-0', props.class]">
    <slot />
  </a-tag>
</template>
