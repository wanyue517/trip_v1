<script setup lang="ts">
defineProps<{
  checked: boolean
  disabled?: boolean
}>()

const emit = defineEmits<{
  'update:checked': [value: boolean]
}>()
</script>

<template>
  <a-switch
    :checked="checked"
    :disabled="disabled"
    size="small"
    @update:checked="(v: boolean) => emit('update:checked', Boolean(v))"
  />
</template>
