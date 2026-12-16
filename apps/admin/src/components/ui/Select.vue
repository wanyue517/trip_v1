<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Check, ChevronDown } from 'lucide-vue-next'
import { cn } from '@/lib/utils'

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
    class?: string
  }>(),
  {
    placeholder: '请选择',
    disabled: false,
    class: ''
  }
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const open = ref(false)
const rootRef = ref<HTMLElement | null>(null)

const selectedLabel = computed(() => {
  return props.options.find((o) => o.value === props.modelValue)?.label ?? props.placeholder
})

function selectOption(val: string) {
  emit('update:modelValue', val)
  open.value = false
}

function handleOutsideClick(e: MouseEvent) {
  if (rootRef.value && !rootRef.value.contains(e.target as Node)) {
    open.value = false
  }
}

onMounted(() => document.addEventListener('mousedown', handleOutsideClick))
onBeforeUnmount(() => document.removeEventListener('mousedown', handleOutsideClick))
</script>

<template>
  <div ref="rootRef" :class="cn('relative inline-block min-w-[140px]', props.class)">
    <button
      type="button"
      :disabled="disabled"
      :class="
        cn(
          'flex h-9 w-full items-center justify-between gap-2 rounded-md border border-input bg-background px-3 py-1.5 text-sm shadow-sm transition-colors hover:bg-accent/40 focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50'
        )
      "
      @click="open = !open"
    >
      <span class="truncate text-left">{{ selectedLabel }}</span>
      <ChevronDown :class="cn('h-4 w-4 shrink-0 text-muted-foreground transition-transform', open && 'rotate-180')" />
    </button>

    <div
      v-if="open"
      class="absolute left-0 z-50 mt-1 max-h-64 w-full min-w-[160px] overflow-auto rounded-md border bg-popover p-1 text-popover-foreground shadow-md"
    >
      <button
        v-for="opt in options"
        :key="opt.value"
        type="button"
        :class="
          cn(
            'flex w-full items-center justify-between gap-2 rounded-sm px-2.5 py-1.5 text-left text-sm transition-colors hover:bg-accent hover:text-accent-foreground',
            opt.value === modelValue && 'bg-accent/70 font-medium'
          )
        "
        @click="selectOption(opt.value)"
      >
        <div class="min-w-0">
          <div class="truncate">{{ opt.label }}</div>
          <div v-if="opt.description" class="truncate text-[11px] text-muted-foreground">
            {{ opt.description }}
          </div>
        </div>
        <Check v-if="opt.value === modelValue" class="h-3.5 w-3.5 shrink-0 text-primary" />
      </button>
    </div>
  </div>
</template>
