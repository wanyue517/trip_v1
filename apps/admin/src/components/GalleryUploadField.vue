<script setup lang="ts">
import { computed, ref } from 'vue'
import { adminApi } from '@/lib/api'
import { message } from 'ant-design-vue'
import { Upload, X, ArrowLeft, ArrowRight, Star } from 'lucide-vue-next'

const props = withDefaults(
  defineProps<{
    modelValue?: string | null
    maxCount?: number
  }>(),
  {
    modelValue: '',
    maxCount: 12
  }
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
  'cover-change': [url: string]
}>()

const uploading = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)
const manualUrl = ref('')

const images = computed<string[]>(() => {
  if (!props.modelValue) return []
  try {
    const parsed = JSON.parse(props.modelValue)
    return Array.isArray(parsed) ? parsed.filter((u) => typeof u === 'string' && u.trim().length > 0) : []
  } catch {
    return []
  }
})

function updateList(next: string[]) {
  const deduped = Array.from(new Set(next.map((s) => s.trim()).filter(Boolean))).slice(0, props.maxCount)
  emit('update:modelValue', JSON.stringify(deduped))
  if (deduped.length > 0) {
    emit('cover-change', deduped[0])
  }
}

async function onFilesSelected(event: Event) {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files || [])
  if (files.length === 0) return
  uploading.value = true
  try {
    const next = [...images.value]
    for (const file of files) {
      if (next.length >= props.maxCount) break
      const res = await adminApi.uploadMediaFile(file)
      if (res.url && !next.includes(res.url)) {
        next.push(res.url)
      }
    }
    updateList(next)
    message.success(`已上传 ${files.length} 张图片`)
  } catch (e: unknown) {
    message.error(e instanceof Error ? e.message : '图片上传失败')
  } finally {
    uploading.value = false
    input.value = ''
  }
}

function addManualUrl() {
  const u = manualUrl.value.trim()
  if (!u) return
  updateList([...images.value, u])
  manualUrl.value = ''
}

function removeAt(idx: number) {
  const next = images.value.filter((_, i) => i !== idx)
  updateList(next)
}

function move(idx: number, delta: number) {
  const target = idx + delta
  if (target < 0 || target >= images.value.length) return
  const next = [...images.value]
  const tmp = next[idx]
  next[idx] = next[target]
  next[target] = tmp
  updateList(next)
}

function setAsCover(idx: number) {
  if (idx === 0 || idx >= images.value.length) return
  const next = [...images.value]
  const [chosen] = next.splice(idx, 1)
  next.unshift(chosen)
  updateList(next)
  message.success('已设为首图封面')
}
</script>

<template>
  <div class="space-y-2.5">
    <div class="flex flex-wrap items-center gap-2">
      <input
        ref="fileInput"
        type="file"
        accept="image/jpeg,image/png,image/webp"
        multiple
        class="hidden"
        @change="onFilesSelected"
      />
      <a-button size="small" type="primary" ghost :loading="uploading" @click="fileInput?.click()">
        <Upload class="mr-1 inline h-3.5 w-3.5" />
        {{ uploading ? '上传中…' : `上传图集 (${images.length}/${maxCount})` }}
      </a-button>

      <a-input
        v-model:value="manualUrl"
        size="small"
        placeholder="或粘贴图片 URL 回车添加"
        style="width: 220px"
        @press-enter="addManualUrl"
      />
      <a-button v-if="manualUrl.trim()" size="small" @click="addManualUrl">添加</a-button>
    </div>

    <a-image-preview-group v-if="images.length > 0">
      <div class="grid grid-cols-3 gap-2.5 sm:grid-cols-4 md:grid-cols-6">
        <div
          v-for="(url, idx) in images"
          :key="`${url}-${idx}`"
          class="group relative overflow-hidden rounded-lg border bg-slate-50"
        >
          <a-image
            :src="adminApi.resolveMediaUrl(url)"
            alt="gallery"
            :height="88"
            width="100%"
            class="block h-[88px] w-full object-cover"
          />
          <span
            v-if="idx === 0"
            class="pointer-events-none absolute left-1 top-1 rounded bg-blue-600/90 px-1.5 py-0.5 text-[10px] font-medium text-white"
          >
            封面
          </span>
          <div
            class="absolute inset-x-0 bottom-0 z-10 flex items-center justify-between bg-black/60 px-1 py-0.5 text-white opacity-0 transition-opacity group-hover:opacity-100"
          >
            <div class="flex items-center gap-0.5">
              <button v-if="idx > 0" type="button" class="p-0.5 hover:text-sky-300" title="前移" @click.stop="move(idx, -1)">
                <ArrowLeft class="h-3 w-3" />
              </button>
              <button
                v-if="idx < images.length - 1"
                type="button"
                class="p-0.5 hover:text-sky-300"
                title="后移"
                @click.stop="move(idx, 1)"
              >
                <ArrowRight class="h-3 w-3" />
              </button>
              <button v-if="idx > 0" type="button" class="p-0.5 hover:text-amber-300" title="设为封面" @click.stop="setAsCover(idx)">
                <Star class="h-3 w-3" />
              </button>
            </div>
            <button type="button" class="p-0.5 hover:text-rose-300" title="删除" @click.stop="removeAt(idx)">
              <X class="h-3 w-3" />
            </button>
          </div>
        </div>
      </div>
    </a-image-preview-group>
    <div v-else class="rounded-lg border border-dashed py-4 text-center text-xs text-slate-400">
      暂无图集，未配置时将自动借用本城热门景点实景图及同省热门城市图兜底
    </div>
  </div>
</template>
