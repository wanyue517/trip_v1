<script setup lang="ts">
export interface TabItem {
  value: string
  label: string
  count?: number
}

defineProps<{
  modelValue: string
  items: TabItem[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()
</script>

<template>
  <a-tabs
    :active-key="modelValue"
    class="vben-inline-tabs [&_.ant-tabs-nav]:!mb-0"
    @update:active-key="(k: string | number) => emit('update:modelValue', String(k))"
  >
    <a-tab-pane v-for="item in items" :key="item.value">
      <template #tab>
        <span class="inline-flex items-center gap-1.5">
          <span>{{ item.label }}</span>
          <a-badge
            v-if="item.count !== undefined"
            :count="item.count"
            :overflow-count="9999"
            :number-style="{
              backgroundColor: modelValue === item.value ? '#e6f4ff' : '#f1f5f9',
              color: modelValue === item.value ? '#1677ff' : '#64748b',
              boxShadow: 'none',
              fontSize: '11px'
            }"
          />
        </span>
      </template>
    </a-tab-pane>
  </a-tabs>
</template>
