<script setup lang="ts">
import { X } from 'lucide-vue-next'

defineProps<{
  open: boolean
  title: string
  maxWidthClass?: string
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open"
      class="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4 backdrop-blur-[1px]"
      @click.self="emit('update:open', false)"
    >
      <div
        :class="[
          'flex max-h-[85vh] w-full flex-col overflow-hidden rounded-xl border bg-card shadow-xl',
          maxWidthClass || 'max-w-2xl'
        ]"
      >
        <div class="flex items-center justify-between border-b px-5 py-3.5">
          <h3 class="text-base font-semibold tracking-tight">{{ title }}</h3>
          <button
            type="button"
            class="rounded-md p-1 text-muted-foreground transition-colors hover:bg-accent hover:text-foreground"
            @click="emit('update:open', false)"
          >
            <X class="h-4 w-4" />
          </button>
        </div>
        <div class="flex-1 overflow-y-auto px-5 py-4">
          <slot />
        </div>
        <div v-if="$slots.footer" class="flex items-center justify-end gap-2 border-t bg-muted/20 px-5 py-3">
          <slot name="footer" />
        </div>
      </div>
    </div>
  </Teleport>
</template>
