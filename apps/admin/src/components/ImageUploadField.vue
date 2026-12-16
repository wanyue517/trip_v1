<script setup lang="ts">
import { computed, ref } from 'vue'
import { adminApi } from '@/lib/api'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import { Upload, X } from 'lucide-vue-next'

const props = withDefaults(defineProps<{
  modelValue: string
  placeholder?: string
}>(), {
  placeholder: '上传图片或填写图片 URL（/api/v1/media/...）'
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

const uploading = ref(false)
const errorMsg = ref('')
const fileInput = ref<HTMLInputElement | null>(null)

const previewSrc = computed(() => adminApi.resolveMediaUrl(props.modelValue))

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  uploading.value = true
  errorMsg.value = ''
  try {
    const res = await adminApi.uploadMediaFile(file)
    emit('update:modelValue', res.url)
  } catch (e: unknown) {
    errorMsg.value = e instanceof Error ? e.message : '图片上传失败'
  } finally {
    uploading.value = false
    input.value = ''
  }
}
</script>

<template>
  <div class="space-y-2">
    <div class="flex items-center gap-2">
      <Input
        :model-value="modelValue"
        :placeholder="placeholder"
        class="flex-1"
        @update:model-value="(val) => emit('update:modelValue', String(val ?? ''))"
      />
      <input
        ref="fileInput"
        type="file"
        accept="image/jpeg,image/png,image/webp"
        class="hidden"
        @change="onFileChange"
      />
      <Button
        type="button"
        variant="outline"
        size="sm"
        :disabled="uploading"
        @click="fileInput?.click()"
      >
        <Upload class="mr-1.5 h-3.5 w-3.5" />
        {{ uploading ? '上传中...' : '上传图片' }}
      </Button>
      <Button
        v-if="modelValue"
        type="button"
        variant="ghost"
        size="sm"
        @click="emit('update:modelValue', '')"
      >
        <X class="h-4 w-4" />
      </Button>
    </div>

    <p v-if="errorMsg" class="text-xs text-destructive">{{ errorMsg }}</p>

    <div v-if="previewSrc" class="overflow-hidden rounded-lg border bg-muted/30 w-44 h-24">
      <img :src="previewSrc" alt="preview" class="h-full w-full object-cover" />
    </div>
  </div>
</template>
