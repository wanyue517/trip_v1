<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  PlusOutlined,
  ReloadOutlined,
  ApiOutlined,
  CheckCircleOutlined,
  EditOutlined,
  DeleteOutlined
} from '@ant-design/icons-vue'
import { api } from '@/lib/api'
import DictTag from '@/components/DictTag.vue'

interface StorageConfigItem {
  id: string
  configName: string
  providerType: 'LOCAL_DISK' | 'S3_COMPATIBLE' | string
  endpoint: string
  region: string
  bucket: string
  accessKey: string
  secretKeyMasked: string
  publicBaseUrl: string
  pathPrefix: string
  localRootDir: string
  directUploadEnabled: boolean
  maxImageMb: number
  maxVideoMb: number
  maxVideoSec: number
  isActive: boolean
  updatedAt?: string | null
}

const loading = ref(false)
const testingId = ref<string | null>(null)
const items = ref<StorageConfigItem[]>([])
const modalOpen = ref(false)
const saving = ref(false)
const editingId = ref<string | null>(null)

const providerOptions = [
  { value: 'S3_COMPATIBLE', label: 'S3 兼容对象存储（OSS / COS / R2 / MinIO / S3）' },
  { value: 'LOCAL_DISK', label: '服务器本地磁盘' }
]

const form = ref({
  configName: '',
  providerType: 'S3_COMPATIBLE',
  endpoint: '',
  region: 'auto',
  bucket: '',
  accessKey: '',
  secretKey: '',
  publicBaseUrl: '',
  pathPrefix: 'uploads',
  localRootDir: './data/media',
  directUploadEnabled: true,
  maxImageMb: 10,
  maxVideoMb: 40,
  maxVideoSec: 60
})

const columns = [
  { title: '配置名称', dataIndex: 'configName', key: 'configName', width: 180 },
  { title: '存储类型', key: 'providerType', width: 145 },
  { title: '访问域名 / 桶', key: 'target', ellipsis: true },
  { title: '直传与限额', key: 'limits', width: 220 },
  { title: '当前状态', key: 'isActive', width: 100 },
  { title: '操作', key: 'action', width: 220, fixed: 'right' as const }
]

async function load() {
  loading.value = true
  try {
    items.value = await api<StorageConfigItem[]>('/api/v1/admin/storage/configs')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  form.value = {
    configName: '',
    providerType: 'S3_COMPATIBLE',
    endpoint: '',
    region: 'auto',
    bucket: '',
    accessKey: '',
    secretKey: '',
    publicBaseUrl: '',
    pathPrefix: 'uploads',
    localRootDir: './data/media',
    directUploadEnabled: true,
    maxImageMb: 10,
    maxVideoMb: 40,
    maxVideoSec: 60
  }
  modalOpen.value = true
}

function openEdit(row: StorageConfigItem) {
  editingId.value = row.id
  form.value = {
    configName: row.configName,
    providerType: row.providerType,
    endpoint: row.endpoint || '',
    region: row.region || 'auto',
    bucket: row.bucket || '',
    accessKey: row.accessKey || '',
    secretKey: '',
    publicBaseUrl: row.publicBaseUrl || '',
    pathPrefix: row.pathPrefix || 'uploads',
    localRootDir: row.localRootDir || './data/media',
    directUploadEnabled: row.directUploadEnabled,
    maxImageMb: row.maxImageMb ?? 10,
    maxVideoMb: row.maxVideoMb ?? 40,
    maxVideoSec: row.maxVideoSec ?? 60
  }
  modalOpen.value = true
}

async function save() {
  if (!form.value.configName.trim()) {
    message.warning('请填写配置名称')
    return
  }
  saving.value = true
  try {
    const url = editingId.value
      ? `/api/v1/admin/storage/configs/${editingId.value}`
      : '/api/v1/admin/storage/configs'
    await api(url, {
      method: editingId.value ? 'PUT' : 'POST',
      body: JSON.stringify(form.value)
    })
    message.success('存储配置已保存')
    modalOpen.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function activate(row: StorageConfigItem) {
  await api(`/api/v1/admin/storage/configs/${row.id}/activate`, { method: 'POST' })
  message.success(`已切换启用：${row.configName}`)
  await load()
}

async function testConn(row: StorageConfigItem) {
  testingId.value = row.id
  try {
    const res = await api<{ ok: boolean; latencyMs: number; message: string }>(
      `/api/v1/admin/storage/configs/${row.id}/test`,
      { method: 'POST' }
    )
    if (res.ok) message.success(`${res.message}（${res.latencyMs}ms）`)
    else message.error(res.message)
  } finally {
    testingId.value = null
  }
}

async function remove(row: StorageConfigItem) {
  await api(`/api/v1/admin/storage/configs/${row.id}`, { method: 'DELETE' })
  message.success('已删除配置')
  await load()
}

onMounted(load)
</script>

<template>
  <div class="space-y-4">
    <a-card size="small">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <span class="text-base font-semibold text-slate-900">资源存储配置中心</span>
        <a-space>
          <a-button :loading="loading" @click="load">
            <template #icon><ReloadOutlined /></template>
            刷新
          </a-button>
          <a-button type="primary" @click="openCreate">
            <template #icon><PlusOutlined /></template>
            新增存储配置
          </a-button>
        </a-space>
      </div>
    </a-card>

    <a-card size="small" :body-style="{ padding: '0' }">
      <a-table
        :columns="columns"
        :data-source="items"
        :loading="loading"
        :scroll="{ x: 960 }"
        row-key="id"
        size="middle"
        :pagination="false"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'providerType'">
            <DictTag dict-type="STORAGE_PROVIDER" :code="record.providerType" />
          </template>
          <template v-else-if="column.key === 'target'">
            <div v-if="record.providerType === 'LOCAL_DISK'" class="font-mono text-xs text-slate-600">
              {{ record.localRootDir || './data/media' }}
            </div>
            <div v-else class="text-xs">
              <div class="font-medium text-slate-800">{{ record.bucket || '-' }}</div>
              <div class="truncate font-mono text-[11px] text-slate-400">
                {{ record.publicBaseUrl || record.endpoint || '-' }}
              </div>
            </div>
          </template>
          <template v-else-if="column.key === 'limits'">
            <a-space :size="4" wrap>
              <a-tag :color="record.directUploadEnabled ? 'blue' : 'default'" class="!m-0">
                {{ record.directUploadEnabled ? '直传' : '中转' }}
              </a-tag>
              <span class="text-xs text-slate-600">
                图≤{{ record.maxImageMb }}MB · 视频≤{{ record.maxVideoMb }}MB / {{ record.maxVideoSec }}s
              </span>
            </a-space>
          </template>
          <template v-else-if="column.key === 'isActive'">
            <a-tag :color="record.isActive ? 'success' : 'default'" class="!m-0">
              {{ record.isActive ? '当前启用' : '备用' }}
            </a-tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-space :size="0" split>
              <a-button type="link" size="small" :loading="testingId === record.id" @click="testConn(record)">
                <template #icon><ApiOutlined /></template>
                测试
              </a-button>
              <a-button v-if="!record.isActive" type="link" size="small" @click="activate(record)">
                <template #icon><CheckCircleOutlined /></template>
                启用
              </a-button>
              <a-button type="link" size="small" @click="openEdit(record)">
                <template #icon><EditOutlined /></template>
                编辑
              </a-button>
              <a-popconfirm v-if="!record.isActive" title="确认删除该存储配置？" @confirm="remove(record)">
                <a-button type="link" size="small" danger>
                  <template #icon><DeleteOutlined /></template>
                  删除
                </a-button>
              </a-popconfirm>
            </a-space>
          </template>
        </template>
      </a-table>
    </a-card>

    <a-modal
      v-model:open="modalOpen"
      :title="editingId ? '编辑存储配置' : '新增存储配置'"
      :confirm-loading="saving"
      :mask-closable="true"
      width="680px"
      @ok="save"
    >
      <a-form layout="vertical" class="mt-2">
        <a-row :gutter="14">
          <a-col :span="12">
            <a-form-item label="配置名称" required>
              <a-input v-model:value="form.configName" placeholder="如：阿里云 OSS 华东 / Cloudflare R2" />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="存储类型">
              <a-select v-model:value="form.providerType" :options="providerOptions" />
            </a-form-item>
          </a-col>

          <template v-if="form.providerType === 'S3_COMPATIBLE'">
            <a-col :span="16">
              <a-form-item label="S3 Endpoint" required>
                <a-input v-model:value="form.endpoint" placeholder="https://oss-cn-hangzhou.aliyuncs.com" />
              </a-form-item>
            </a-col>
            <a-col :span="8">
              <a-form-item label="Region">
                <a-input v-model:value="form.region" placeholder="auto / cn-hangzhou" />
              </a-form-item>
            </a-col>
            <a-col :span="12">
              <a-form-item label="Bucket 名称" required>
                <a-input v-model:value="form.bucket" placeholder="qinglv-media" />
              </a-form-item>
            </a-col>
            <a-col :span="12">
              <a-form-item label="公开访问域名 / CDN">
                <a-input v-model:value="form.publicBaseUrl" placeholder="https://cdn.example.com" />
              </a-form-item>
            </a-col>
            <a-col :span="12">
              <a-form-item label="Access Key" required>
                <a-input v-model:value="form.accessKey" />
              </a-form-item>
            </a-col>
            <a-col :span="12">
              <a-form-item :label="editingId ? 'Secret Key（留空保持不变）' : 'Secret Key'">
                <a-input-password v-model:value="form.secretKey" />
              </a-form-item>
            </a-col>
          </template>

          <template v-else>
            <a-col :span="24">
              <a-form-item label="服务器本地落盘目录">
                <a-input v-model:value="form.localRootDir" placeholder="./data/media" />
              </a-form-item>
            </a-col>
          </template>

          <a-col :span="8">
            <a-form-item label="图片上限 (MB)">
              <a-input-number v-model:value="form.maxImageMb" :min="1" :max="50" style="width: 100%" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="视频上限 (MB)">
              <a-input-number v-model:value="form.maxVideoMb" :min="5" :max="200" style="width: 100%" />
            </a-form-item>
          </a-col>
          <a-col :span="8">
            <a-form-item label="视频时长上限 (秒)">
              <a-input-number v-model:value="form.maxVideoSec" :min="10" :max="300" style="width: 100%" />
            </a-form-item>
          </a-col>

          <a-col :span="12">
            <a-form-item label="路径前缀">
              <a-input v-model:value="form.pathPrefix" placeholder="uploads" />
            </a-form-item>
          </a-col>
          <a-col :span="12">
            <a-form-item label="客户端直传">
              <a-switch v-model:checked="form.directUploadEnabled" checked-children="开启直传" un-checked-children="服务端中转" />
            </a-form-item>
          </a-col>
        </a-row>
      </a-form>
    </a-modal>
  </div>
</template>
