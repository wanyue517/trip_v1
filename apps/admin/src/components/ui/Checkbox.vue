<script setup lang="ts">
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
</script>

<template>
  <a-checkbox
    :checked="checked"
    :disabled="disabled"
    :class="props.class"
    @update:checked="(v: boolean) => emit('update:checked', v)"
  >
    <span v-if="label">{{ label }}</span>
  </a-checkbox>
</template>
