<script setup lang="ts">
import { computed } from 'vue'

interface Props {
  variant?: 'default' | 'destructive' | 'outline' | 'secondary' | 'ghost'
  size?: 'default' | 'sm' | 'lg' | 'icon'
  type?: 'button' | 'submit' | 'reset'
  disabled?: boolean
  class?: string
}

const props = withDefaults(defineProps<Props>(), {
  variant: 'default',
  size: 'default',
  type: 'button',
  disabled: false,
  class: ''
})

const antType = computed<'primary' | 'default' | 'text'>(() => {
  if (props.variant === 'default' || props.variant === 'destructive') return 'primary'
  if (props.variant === 'ghost') return 'text'
  return 'default'
})

const antSize = computed<'small' | 'middle' | 'large'>(() => {
  if (props.size === 'sm' || props.size === 'icon') return 'small'
  if (props.size === 'lg') return 'large'
  return 'middle'
})
</script>

<template>
  <a-button
    :type="antType"
    :danger="variant === 'destructive'"
    :size="antSize"
    :html-type="type"
    :disabled="disabled"
    :class="['inline-flex items-center justify-center gap-1.5', props.class]"
  >
    <slot />
  </a-button>
</template>
