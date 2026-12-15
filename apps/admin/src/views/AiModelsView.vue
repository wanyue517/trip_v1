<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Bot, CheckCircle2, Play, Plus, Pencil, Trash2, Zap } from 'lucide-vue-next'
import { adminApi as api, type AiModelConfigItem, type AiModelTestResult } from '@/lib/api'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'

const models = ref<AiModelConfigItem[]>([])
const loading = ref(false)
const saving = ref(false)
const testingId = ref<string | null>(null)
const testResults = reactive<Record<string, AiModelTestResult>>({})
const errorMsg = ref('')

const showForm = ref(false)
const editingId = ref<string | null>(null)
const form = reactive({
  configName: '',
  provider: 'openai',
  baseUrl: 'https://api.deepseek.com/v1',
  apiKey: '',
  modelName: 'deepseek-chat',
  timeoutSeconds: 180,
  temperature: 0.3,
  activate: true,
  remark: ''
})

const presets = [
  {
    label: 'DeepSeek',
    provider: 'deepseek',
    baseUrl: 'https://api.deepseek.com/v1',
    modelName: 'deepseek-chat',
    timeoutSeconds: 60
  },
  {
    label: '通义千问',
    provider: 'qwen',
    baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    modelName: 'qwen-plus',
    timeoutSeconds: 60
  },
  {
    label: '智谱 GLM',
    provider: 'glm',
    baseUrl: 'https://open.bigmodel.cn/api/paas/v4',
    modelName: 'glm-4-plus',
    timeoutSeconds: 60
  },
  {
    label: 'Kimi',
    provider: 'moonshot',
    baseUrl: 'https://api.moonshot.cn/v1',
    modelName: 'moonshot-v1-8k',
    timeoutSeconds: 60
  },
  {
    label: '本地 llama.cpp',
    provider: 'local',
    baseUrl: 'http://127.0.0.1:18080/v1',
    modelName: 'qwen4-35b-a3b',
    timeoutSeconds: 180
  }
]

async function load() {
  loading.value = true
  errorMsg.value = ''
  try {
    models.value = await api.listAiModels()
  } catch (err: any) {
    errorMsg.value = err?.message || '加载失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  form.configName = ''
  form.provider = 'deepseek'
  form.baseUrl = 'https://api.deepseek.com/v1'
  form.apiKey = ''
  form.modelName = 'deepseek-chat'
  form.timeoutSeconds = 60
  form.temperature = 0.3
  form.activate = models.value.length === 0
  form.remark = ''
  showForm.value = true
}

function openEdit(item: AiModelConfigItem) {
  editingId.value = item.id
  form.configName = item.configName
  form.provider = item.provider
  form.baseUrl = item.baseUrl
  form.apiKey = ''
  form.modelName = item.modelName
  form.timeoutSeconds = item.timeoutSeconds
  form.temperature = item.temperature
  form.activate = item.active
  form.remark = item.remark || ''
  showForm.value = true
}

function applyPreset(p: (typeof presets)[number]) {
  if (!form.configName) {
    form.configName = `${p.label} (${p.modelName})`
  }
  form.provider = p.provider
  form.baseUrl = p.baseUrl
  form.modelName = p.modelName
  form.timeoutSeconds = p.timeoutSeconds
}

async function submitForm() {
  saving.value = true
  errorMsg.value = ''
  try {
    if (editingId.value) {
      await api.updateAiModel(editingId.value, {
        configName: form.configName,
        provider: form.provider,
        baseUrl: form.baseUrl,
        apiKey: form.apiKey || undefined,
        modelName: form.modelName,
        timeoutSeconds: Number(form.timeoutSeconds) || 180,
        temperature: Number(form.temperature) || 0.3,
        activate: form.activate,
        remark: form.remark
      })
    } else {
      await api.createAiModel({
        configName: form.configName,
        provider: form.provider,
        baseUrl: form.baseUrl,
        apiKey: form.apiKey,
        modelName: form.modelName,
        timeoutSeconds: Number(form.timeoutSeconds) || 180,
        temperature: Number(form.temperature) || 0.3,
        activate: form.activate,
        remark: form.remark
      })
    }
    showForm.value = false
    await load()
  } catch (err: any) {
    errorMsg.value = err?.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function activateModel(item: AiModelConfigItem) {
  errorMsg.value = ''
  try {
    await api.activateAiModel(item.id)
    await load()
  } catch (err: any) {
    errorMsg.value = err?.message || '启用失败'
  }
}

async function testModel(item: AiModelConfigItem) {
  testingId.value = item.id
  try {
    testResults[item.id] = await api.testAiModel(item.id)
  } catch (err: any) {
    testResults[item.id] = {
      success: false,
      latencyMs: 0,
      modelName: item.modelName,
      errorMessage: err?.message || '测试请求异常'
    }
  } finally {
    testingId.value = null
  }
}

async function deleteModel(item: AiModelConfigItem) {
  if (!confirm(`确定删除模型配置「${item.configName}」吗？`)) return
  try {
    await api.deleteAiModel(item.id)
    await load()
  } catch (err: any) {
    errorMsg.value = err?.message || '删除失败'
  }
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <div class="flex items-center justify-between">
      <div>
        <h1 class="text-2xl font-bold tracking-tight">AI 模型配置</h1>
      </div>
      <Button @click="openCreate">
        <Plus class="h-4 w-4" />
        <span>新增模型</span>
      </Button>
    </div>

    <div v-if="errorMsg" class="rounded-lg border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive">
      {{ errorMsg }}
    </div>

    <!-- Create / Edit Form Card -->
    <Card v-if="showForm" class="p-6 space-y-4">
      <div class="flex items-center justify-between">
        <h2 class="text-lg font-semibold">{{ editingId ? '编辑模型配置' : '新增 AI 模型' }}</h2>
        <div class="flex flex-wrap gap-2">
          <Button
            v-for="p in presets"
            :key="p.label"
            variant="outline"
            size="sm"
            type="button"
            @click="applyPreset(p)"
          >
            {{ p.label }}
          </Button>
        </div>
      </div>

      <div class="grid gap-4 md:grid-cols-2">
        <div class="space-y-1.5">
          <label class="text-sm font-medium">配置名称</label>
          <Input v-model="form.configName" placeholder="如：本地 Qwen4-35B / 线上 DeepSeek" />
        </div>
        <div class="space-y-1.5">
          <label class="text-sm font-medium">厂商标识</label>
          <Input v-model="form.provider" placeholder="openai / deepseek / qwen / local" />
        </div>
        <div class="space-y-1.5">
          <label class="text-sm font-medium">Base URL</label>
          <Input v-model="form.baseUrl" placeholder="https://api.deepseek.com/v1" />
        </div>
        <div class="space-y-1.5">
          <label class="text-sm font-medium">模型名称 (Model)</label>
          <Input v-model="form.modelName" placeholder="deepseek-chat / qwen4-35b-a3b" />
        </div>
        <div class="space-y-1.5">
          <label class="text-sm font-medium">API Key {{ editingId ? '（留空不修改）' : '' }}</label>
          <Input v-model="form.apiKey" type="password" placeholder="sk-..." />
        </div>
        <div class="grid grid-cols-2 gap-3">
          <div class="space-y-1.5">
            <label class="text-sm font-medium">超时（秒）</label>
            <Input v-model.number="form.timeoutSeconds" type="number" min="15" max="300" />
          </div>
          <div class="space-y-1.5">
            <label class="text-sm font-medium">温度</label>
            <Input v-model.number="form.temperature" type="number" step="0.1" min="0" max="1.5" />
          </div>
        </div>
      </div>

      <div class="space-y-1.5">
        <label class="text-sm font-medium">备注</label>
        <Input v-model="form.remark" placeholder="用途或环境备注" />
      </div>

      <div class="flex items-center justify-between pt-2">
        <label class="flex items-center gap-2 text-sm font-medium cursor-pointer">
          <input v-model="form.activate" type="checkbox" class="h-4 w-4 accent-primary" />
          <span>保存后立即启用</span>
        </label>
        <div class="flex gap-2">
          <Button variant="outline" @click="showForm = false">取消</Button>
          <Button :disabled="saving" @click="submitForm">{{ saving ? '保存中…' : '保存配置' }}</Button>
        </div>
      </div>
    </Card>

    <!-- Model List -->
    <div v-if="loading" class="py-12 text-center text-sm text-muted-foreground">加载中…</div>

    <div v-else-if="models.length === 0" class="rounded-xl border bg-card py-14 text-center">
      <Bot class="mx-auto mb-3 h-10 w-10 text-muted-foreground/60" />
      <p class="text-sm font-medium">暂无 AI 模型配置</p>
      <Button class="mt-4" @click="openCreate">立即添加</Button>
    </div>

    <div v-else class="grid gap-4 md:grid-cols-2">
      <Card
        v-for="item in models"
        :key="item.id"
        class="p-5 flex flex-col justify-between gap-4 transition-all"
        :class="item.active ? 'border-primary ring-1 ring-primary/30' : ''"
      >
        <div class="space-y-3">
          <div class="flex items-start justify-between gap-2">
            <div class="space-y-1">
              <div class="flex items-center gap-2">
                <h3 class="font-semibold text-base">{{ item.configName }}</h3>
                <Badge v-if="item.active" variant="default">已启用</Badge>
                <Badge v-else variant="secondary">{{ item.provider }}</Badge>
              </div>
              <p class="text-xs font-mono text-muted-foreground">{{ item.modelName }}</p>
            </div>
            <CheckCircle2 v-if="item.active" class="h-5 w-5 text-primary shrink-0" />
          </div>

          <div class="space-y-1 rounded-lg bg-muted/50 p-3 text-xs">
            <div class="flex justify-between gap-2">
              <span class="text-muted-foreground">Base URL</span>
              <span class="font-mono truncate max-w-[260px]">{{ item.baseUrl }}</span>
            </div>
            <div class="flex justify-between gap-2">
              <span class="text-muted-foreground">API Key</span>
              <span class="font-mono">{{ item.apiKeyMasked }}</span>
            </div>
            <div class="flex justify-between gap-2">
              <span class="text-muted-foreground">超时 / 温度</span>
              <span>{{ item.timeoutSeconds }}s / {{ item.temperature }}</span>
            </div>
          </div>

          <p v-if="item.remark" class="text-xs text-muted-foreground">{{ item.remark }}</p>

          <!-- Connectivity test result -->
          <div
            v-if="testResults[item.id]"
            class="rounded-lg px-3 py-2 text-xs"
            :class="
              testResults[item.id].success
                ? 'bg-emerald-500/10 text-emerald-700'
                : 'bg-destructive/10 text-destructive'
            "
          >
            <template v-if="testResults[item.id].success">
              连通成功（{{ testResults[item.id].latencyMs }}ms）：{{ testResults[item.id].replyPreview }}
            </template>
            <template v-else>
              连接失败（{{ testResults[item.id].latencyMs }}ms）：{{ testResults[item.id].errorMessage }}
            </template>
          </div>
        </div>

        <div class="flex items-center justify-between border-t pt-3">
          <div class="flex gap-2">
            <Button
              v-if="!item.active"
              size="sm"
              @click="activateModel(item)"
            >
              <Play class="h-3.5 w-3.5" />
              <span>启用</span>
            </Button>
            <Button
              variant="outline"
              size="sm"
              :disabled="testingId === item.id"
              @click="testModel(item)"
            >
              <Zap class="h-3.5 w-3.5" />
              <span>{{ testingId === item.id ? '测试中…' : '测连通' }}</span>
            </Button>
          </div>
          <div class="flex gap-1">
            <Button variant="ghost" size="sm" @click="openEdit(item)">
              <Pencil class="h-3.5 w-3.5" />
            </Button>
            <Button variant="ghost" size="sm" class="text-destructive" @click="deleteModel(item)">
              <Trash2 class="h-3.5 w-3.5" />
            </Button>
          </div>
        </div>
      </Card>
    </div>
  </div>
</template>
