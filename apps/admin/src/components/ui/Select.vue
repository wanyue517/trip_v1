<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Check, ChevronDown, Search } from 'lucide-vue-next'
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

const open = ref(false)
const keyword = ref('')
const rootRef = ref<HTMLElement | null>(null)

const shouldSearch = computed(() => props.searchable || props.options.length > 15)

const filteredOptions = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw || !shouldSearch.value) return props.options
  return props.options.filter(
    (o) =>
      o.label.toLowerCase().includes(kw) ||
      o.value.toLowerCase().includes(kw) ||
      (o.description && o.description.toLowerCase().includes(kw))
  )
})

const selectedLabel = computed(() => {
  return props.options.find((o) => o.value === props.modelValue)?.label ?? props.placeholder
})

function selectOption(val: string) {
  emit('update:modelValue', val)
  emit('change', val)
  open.value = false
  keyword.value = ''
}

function handleOutsideClick(e: MouseEvent) {
  if (rootRef.value && !rootRef.value.contains(e.target as Node)) {
    open.value = false
    keyword.value = ''
  }
}

watch(open, (v) => {
  if (!v) keyword.value = ''
})

onMounted(() => document.addEventListener('mousedown', handleOutsideClick))
onBeforeUnmount(() => document.removeEventListener('mousedown', handleOutsideClick))
</script>

<template>
  <div ref="rootRef" :class="cn('relative inline-block min-w-[120px]', props.class)">
    <button
      type="button"
      :disabled="disabled"
      :class="
        cn(
          'flex w-full items-center justify-between gap-2 rounded-md border border-input bg-background px-3 shadow-sm transition-colors hover:bg-accent/40 focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
          size === 'sm' ? 'h-8 px-2.5 text-xs' : 'h-9 py-1.5 text-sm'
        )
      "
      @click="open = !open"
    >
      <span class="truncate text-left">{{ selectedLabel }}</span>
      <ChevronDown :class="cn('h-4 w-4 shrink-0 text-muted-foreground transition-transform', open && 'rotate-180')" />
    </button>

    <div
      v-if="open"
      class="absolute left-0 z-50 mt-1 flex max-h-72 w-full min-w-[168px] flex-col rounded-md border bg-popover text-popover-foreground shadow-md"
    >
      <div v-if="shouldSearch" class="flex items-center gap-1.5 border-b px-2.5 py-1.5">
        <Search class="h-3.5 w-3.5 shrink-0 text-muted-foreground" />
        <input
          v-model="keyword"
          type="text"
          placeholder="搜索选项..."
          class="w-full bg-transparent text-xs outline-none placeholder:text-muted-foreground"
        />
      </div>
      <div class="overflow-y-auto p-1">
        <button
          v-for="opt in filteredOptions"
          :key="opt.value"
          type="button"
          :class="
            cn(
              'flex w-full items-center justify-between gap-2 rounded-sm px-2.5 py-1.5 text-left text-sm transition-colors hover:bg-accent hover:text-accent-foreground',
              size === 'sm' && 'text-xs',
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
        <div v-if="filteredOptions.length === 0" class="px-2.5 py-4 text-center text-xs text-muted-foreground">
          无匹配项
        </div>
      </div>
    </div>
  </div>
</template>
