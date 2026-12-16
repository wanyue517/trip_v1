<script setup lang="ts">
import { Check } from 'lucide-vue-next'
import { cn } from '@/lib/utils'

const props = withDefaults(
  defineProps<{
    checked: boolean
    label?: string
    disabled?: boolean
    class?: string
  }>(),
  {
    label: '',
    disabled: false,
    class: ''
  }
)

const emit = defineEmits<{
  'update:checked': [value: boolean]
}>()

function toggle() {
  if (!props.disabled) {
    emit('update:checked', !props.checked)
  }
}
</script>

<template>
  <button
    type="button"
    role="checkbox"
    :aria-checked="checked"
    :disabled="disabled"
    :class="cn('inline-flex items-center gap-2 text-sm disabled:cursor-not-allowed disabled:opacity-50', props.class)"
    @click="toggle"
  >
    <span
      :class="
        cn(
          'flex h-4 w-4 shrink-0 items-center justify-center rounded border transition-colors',
          checked
            ? 'border-primary bg-primary text-primary-foreground'
            : 'border-input bg-background hover:border-primary/60'
        )
      "
    >
      <Check v-if="checked" class="h-3 w-3 stroke-[3]" />
    </span>
    <span v-if="label" class="select-none text-foreground">{{ label }}</span>
  </button>
</template>
