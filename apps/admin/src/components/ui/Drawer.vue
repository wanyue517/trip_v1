<script setup lang="ts">
import { onBeforeUnmount, onMounted, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import { cn } from '@/lib/utils'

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

function close() {
  emit('update:open', false)
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Escape' && props.open) close()
}

watch(
  () => props.open,
  (val) => {
    document.body.style.overflow = val ? 'hidden' : ''
  }
)

onMounted(() => document.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKeydown)
  document.body.style.overflow = ''
})
</script>

<template>
  <Teleport to="body">
    <div v-if="open" class="fixed inset-0 z-50 flex justify-end">
      <div class="fixed inset-0 bg-black/40 backdrop-blur-[1px] transition-opacity" @click="close" />
      <aside
        :class="
          cn(
            'relative z-10 flex h-full w-full flex-col border-l bg-background shadow-2xl',
            props.widthClass
          )
        "
      >
        <header class="flex items-start justify-between gap-3 border-b px-6 py-4">
          <div class="min-w-0 flex-1">
            <h2 v-if="title" class="truncate text-lg font-semibold tracking-tight">{{ title }}</h2>
            <p v-if="subtitle" class="mt-0.5 truncate text-xs text-muted-foreground">{{ subtitle }}</p>
            <div v-if="$slots.badges" class="mt-2 flex flex-wrap items-center gap-1.5">
              <slot name="badges" />
            </div>
          </div>
          <Button variant="ghost" size="icon" class="h-8 w-8 shrink-0" @click="close">
            <X class="h-4 w-4" />
          </Button>
        </header>

        <div class="flex-1 overflow-y-auto px-6 py-5">
          <slot />
        </div>

        <footer v-if="$slots.footer" class="flex items-center justify-end gap-2 border-t bg-muted/20 px-6 py-3">
          <slot name="footer" />
        </footer>
      </aside>
    </div>
  </Teleport>
</template>
