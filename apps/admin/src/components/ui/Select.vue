<script setup lang="ts">
import { computed } from 'vue'

export interface SelectOption {
  value: string
  label: string
  description?: string
}

const props = withDefaults(
  defineProps<{
    modelValue: string
    options: SelectOption[]
    placeholder?: string
    disabled?: boolean
    searchable?: boolean
    size?: 'sm' | 'md'
    class?: string
  }>(),
  {
    placeholder: '请选择',
    disabled: false,
    searchable: false,
    size: 'md',
    class: ''
  }
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
  change: [value: string]
}>()

const antOptions = computed(() =>
  props.options.map((o) => ({
    value: o.value,
    label: o.description ? `${o.label} · ${o.description}` : o.label
  }))
)

const shouldSearch = computed(() => props.searchable || props.options.length > 10)

function onUpdate(val: unknown) {
  const next = val == null ? '' : String(val)
  emit('update:modelValue', next)
  emit('change', next)
}
</script>

<template>
  <a-select
    :value="modelValue"
    :options="antOptions"
    :placeholder="placeholder"
    :disabled="disabled"
    :show-search="shouldSearch"
    :size="size === 'sm' ? 'small' : 'middle'"
    option-filter-prop="label"
    :class="['min-w-[120px]', props.class]"
    @update:value="onUpdate"
  />
</template>
