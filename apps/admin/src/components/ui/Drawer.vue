<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    open: boolean
    title?: string
    subtitle?: string
    widthClass?: string
  }>(),
  {
    title: '',
    subtitle: '',
    widthClass: 'max-w-xl'
  }
)

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const drawerWidth = computed(() => {
  const cls = props.widthClass || ''
  if (cls.includes('max-w-3xl')) return 780
  if (cls.includes('max-w-2xl')) return 680
  if (cls.includes('max-w-lg')) return 520
  return 600
})
</script>

<template>
  <a-drawer
    :open="open"
    :width="drawerWidth"
    placement="right"
    destroy-on-close
    @update:open="(v: boolean) => emit('update:open', v)"
    @close="emit('update:open', false)"
  >
    <template #title>
      <div class="min-w-0">
        <div v-if="title" class="truncate text-base font-semibold text-slate-900">{{ title }}</div>
        <div v-if="subtitle" class="mt-0.5 truncate text-xs font-normal text-slate-500">{{ subtitle }}</div>
        <div v-if="$slots.badges" class="mt-2 flex flex-wrap items-center gap-1.5">
          <slot name="badges" />
        </div>
      </div>
    </template>

    <slot />

    <template v-if="$slots.footer" #footer>
      <div class="flex items-center justify-end gap-2">
        <slot name="footer" />
      </div>
    </template>
  </a-drawer>
</template>
