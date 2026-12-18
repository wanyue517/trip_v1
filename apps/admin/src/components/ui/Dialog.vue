<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  open: boolean
  title: string
  maxWidthClass?: string
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const modalWidth = computed(() => {
  const cls = props.maxWidthClass || ''
  if (cls.includes('max-w-4xl')) return 900
  if (cls.includes('max-w-3xl')) return 780
  if (cls.includes('max-w-xl')) return 600
  if (cls.includes('max-w-lg')) return 520
  if (cls.includes('max-w-md')) return 460
  return 680
})
</script>

<template>
  <a-modal
    :open="open"
    :title="title"
    :width="modalWidth"
    :footer="$slots.footer ? undefined : null"
    destroy-on-close
    @update:open="(v: boolean) => emit('update:open', v)"
    @cancel="emit('update:open', false)"
  >
    <slot />
    <template v-if="$slots.footer" #footer>
      <div class="flex items-center justify-end gap-2">
        <slot name="footer" />
      </div>
    </template>
  </a-modal>
</template>
