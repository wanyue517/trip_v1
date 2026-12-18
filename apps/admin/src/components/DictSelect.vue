<script setup lang="ts">
import { computed } from 'vue'
import { dictOptions } from '@/lib/dict'

const props = defineProps<{
  modelValue?: string | null
  dictType: string
  allLabel?: string
  placeholder?: string
  allowClear?: boolean
  size?: 'small' | 'middle' | 'large'
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
  change: [value: string]
}>()

const options = computed(() => dictOptions(props.dictType, props.allLabel))

function onChange(val: unknown) {
  const next = val == null ? '' : String(val)
  emit('update:modelValue', next)
  emit('change', next)
}
</script>

<template>
  <a-select
    :value="modelValue ?? ''"
    :options="options"
    :placeholder="placeholder || '请选择'"
    :allow-clear="allowClear"
    :size="size || 'middle'"
    show-search
    option-filter-prop="label"
    class="min-w-[130px]"
    @update:value="onChange"
  />
</template>
