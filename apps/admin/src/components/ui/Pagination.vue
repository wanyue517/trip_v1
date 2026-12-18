<script setup lang="ts">
const props = withDefaults(
  defineProps<{
    total: number
    page: number
    pageSize: number
    pageSizes?: number[]
  }>(),
  {
    pageSizes: () => [12, 20, 50, 100]
  }
)

const emit = defineEmits<{
  (e: 'update:page', value: number): void
  (e: 'update:pageSize', value: number): void
}>()

function onChange(nextPage: number, nextSize: number) {
  if (nextSize !== props.pageSize) {
    emit('update:pageSize', nextSize)
    emit('update:page', 1)
  } else {
    emit('update:page', nextPage)
  }
}
</script>

<template>
  <div class="flex items-center justify-end border-t border-slate-100 bg-white px-4 py-3">
    <a-pagination
      :current="page"
      :page-size="pageSize"
      :total="total"
      :page-size-options="pageSizes.map(String)"
      show-size-changer
      show-quick-jumper
      :show-total="(t: number) => `共 ${t} 条`"
      size="small"
      @change="onChange"
    />
  </div>
</template>
