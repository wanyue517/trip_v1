<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Plus, Trash2, Edit3, Sparkles, Save, X } from 'lucide-vue-next'
import { adminApi, type AdminTagItem, type TagContextRule } from '@/lib/api'
import Button from '@/components/ui/Button.vue'
import Card from '@/components/ui/Card.vue'
import Input from '@/components/ui/Input.vue'
import Badge from '@/components/ui/Badge.vue'
import Switch from '@/components/ui/Switch.vue'

const tags = ref<AdminTagItem[]>([])
const loading = ref(false)
const error = ref('')
const filterScope = ref('POI')
const filterPolarity = ref('')
const keyword = ref('')

const showEditor = ref(false)
const editingId = ref<string | null>(null)
const saving = ref(false)

interface RuleDraft {
  dimension: string
  values: string[]
  scoreDelta: number
  badge: string
}

const form = ref({
  tagCode: '',
  tagName: '',
  category: 'LEVEL',
  scope: 'POI',
  polarity: 'POSITIVE',
  defaultScoreDelta: 10,
  decayHalfLifeDays: '' as string | number,
  badgeColor: 'emerald',
  synonymsText: '',
  enabled: true,
  rules: [] as RuleDraft[]
})

const DIMENSION_OPTIONS: Record<string, { label: string; values: Array<{ code: string; label: string }> }> = {
  weather: {
    label: '天气',
    values: [
      { code: 'CLEAR', label: '晴朗' },
      { code: 'RAIN', label: '雨天' },
      { code: 'SNOW', label: '雪天' },
      { code: 'EXTREME_HEAT', label: '高温(>34°C)' },
      { code: 'EXTREME_COLD', label: '严寒(<0°C)' }
    ]
  },
  timeSlot: {
    label: '时段',
    values: [
      { code: 'MORNING', label: '上午' },
      { code: 'LUNCH', label: '午间饭点' },
      { code: 'AFTERNOON', label: '下午' },
      { code: 'EVENING', label: '傍晚日落' },
      { code: 'DINNER', label: '晚间饭点' },
      { code: 'NIGHT', label: '夜间' }
    ]
  },
  calendar: {
    label: '日期类型',
    values: [
      { code: 'WORKDAY', label: '工作日' },
      { code: 'WEEKEND', label: '周末' },
      { code: 'NATIONAL_HOLIDAY', label: '法定节假日' }
    ]
  },
  season: {
    label: '季节',
    values: [
      { code: 'SPRING', label: '春季' },
      { code: 'SUMMER', label: '夏季' },
      { code: 'AUTUMN', label: '秋季' },
      { code: 'WINTER', label: '冬季' }
    ]
  },
  traveler: {
    label: '同行偏好',
    values: [
      { code: 'FAMILY_KIDS', label: '亲子' },
      { code: 'ELDERLY', label: '长辈' },
      { code: 'PHOTO', label: '摄影出片' },
      { code: 'BUDGET', label: '高性价比' }
    ]
  }
}

const POLARITY_LABEL: Record<string, string> = {
  POSITIVE: '正向亮点',
  NEUTRAL: '客观属性',
  NEGATIVE_SOFT: '负面避坑',
  HARD_BLOCK: '硬性闭馆'
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    tags.value = await adminApi.listTags({
      scope: filterScope.value || undefined,
      polarity: filterPolarity.value || undefined,
      keyword: keyword.value || undefined
    })
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '加载失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  form.value = {
    tagCode: '',
    tagName: '',
    category: 'LEVEL',
    scope: 'POI',
    polarity: 'POSITIVE',
    defaultScoreDelta: 10,
    decayHalfLifeDays: '',
    badgeColor: 'emerald',
    synonymsText: '',
    enabled: true,
    rules: []
  }
  showEditor.value = true
}

function openEdit(item: AdminTagItem) {
  editingId.value = item.id
  const rules: RuleDraft[] = (item.contextRules || []).map((r) => {
    const dim = Object.keys(r.when || {})[0] || 'weather'
    return {
      dimension: dim,
      values: [...((r.when && r.when[dim]) || [])],
      scoreDelta: r.scoreDelta ?? 0,
      badge: r.badge || ''
    }
  })
  form.value = {
    tagCode: item.tagCode,
    tagName: item.tagName,
    category: item.category,
    scope: item.scope || 'POI',
    polarity: item.polarity || 'POSITIVE',
    defaultScoreDelta: item.defaultScoreDelta ?? 0,
    decayHalfLifeDays: item.decayHalfLifeDays ?? '',
    badgeColor: item.badgeColor || 'emerald',
    synonymsText: (item.synonyms || []).join(', '),
    enabled: item.enabled,
    rules
  }
  showEditor.value = true
}

function addRule() {
  form.value.rules.push({ dimension: 'weather', values: ['RAIN'], scoreDelta: 20, badge: '' })
}

function toggleRuleValue(rule: RuleDraft, code: string) {
  const idx = rule.values.indexOf(code)
  if (idx >= 0) rule.values.splice(idx, 1)
  else rule.values.push(code)
}

async function save() {
  saving.value = true
  error.value = ''
  try {
    const contextRules: TagContextRule[] = form.value.rules
      .filter((r) => r.values.length > 0)
      .map((r) => ({
        when: { [r.dimension]: r.values },
        scoreDelta: Number(r.scoreDelta) || 0,
        badge: r.badge.trim() || undefined
      }))
    const payload = {
      tagCode: form.value.tagCode.trim().toUpperCase(),
      tagName: form.value.tagName.trim(),
      category: form.value.category.trim().toUpperCase(),
      scope: form.value.scope,
      polarity: form.value.polarity,
      defaultScoreDelta: Number(form.value.defaultScoreDelta) || 0,
      decayHalfLifeDays:
        form.value.decayHalfLifeDays === '' || form.value.decayHalfLifeDays === null
          ? null
          : Number(form.value.decayHalfLifeDays),
      badgeColor: form.value.badgeColor,
      synonyms: form.value.synonymsText
        .split(/[,，]/)
        .map((s) => s.trim())
        .filter(Boolean),
      contextRules,
      enabled: form.value.enabled
    }
    if (editingId.value) {
      await adminApi.updateTag(editingId.value, payload)
    } else {
      await adminApi.createTag(payload)
    }
    showEditor.value = false
    await load()
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

async function removeTag(item: AdminTagItem) {
  if (!confirm(`确认删除标签「${item.tagName}」？`)) return
  await adminApi.deleteTag(item.id)
  await load()
}

function polarityClass(p: string) {
  if (p === 'HARD_BLOCK') return 'bg-rose-600 text-white'
  if (p === 'NEGATIVE_SOFT') return 'bg-rose-100 text-rose-700'
  if (p === 'NEUTRAL') return 'bg-slate-100 text-slate-700'
  return 'bg-emerald-100 text-emerald-700'
}

onMounted(load)
</script>

<template>
  <div class="space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <h1 class="text-2xl font-semibold tracking-tight">标签与场景规则</h1>
      <Button @click="openCreate">
        <Plus class="h-4 w-4" />
        <span>新增标签</span>
      </Button>
    </div>

    <Card class="p-4">
      <div class="flex flex-wrap items-center gap-3">
        <select v-model="filterScope" class="h-9 rounded-md border bg-background px-3 text-sm" @change="load">
          <option value="">全部作用域</option>
          <option value="POI">景点标签 (POI)</option>
          <option value="CITY">城市标签 (CITY)</option>
          <option value="BOTH">通用 (BOTH)</option>
        </select>
        <select v-model="filterPolarity" class="h-9 rounded-md border bg-background px-3 text-sm" @change="load">
          <option value="">全部极性</option>
          <option value="POSITIVE">正向亮点</option>
          <option value="NEUTRAL">客观属性</option>
          <option value="NEGATIVE_SOFT">负面避坑</option>
          <option value="HARD_BLOCK">硬性闭馆</option>
        </select>
        <Input v-model="keyword" placeholder="搜索编码或名称" class="w-56" @keyup.enter="load" />
        <Button variant="outline" size="sm" @click="load">查询</Button>
      </div>
    </Card>

    <div v-if="error" class="rounded-lg border border-destructive/30 bg-destructive/10 px-4 py-2 text-sm text-destructive">
      {{ error }}
    </div>

    <Card class="overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-sm">
          <thead class="border-b bg-muted/40 text-left text-xs text-muted-foreground">
            <tr>
              <th class="px-4 py-3">标签</th>
              <th class="px-4 py-3">极性 / 作用域</th>
              <th class="px-4 py-3">默认分 / 半衰期</th>
              <th class="px-4 py-3">场景联动规则</th>
              <th class="px-4 py-3">状态</th>
              <th class="px-4 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y">
            <tr v-for="t in tags" :key="t.id" class="hover:bg-muted/20">
              <td class="px-4 py-3">
                <div class="font-medium">{{ t.tagName }}</div>
                <div class="text-xs text-muted-foreground font-mono">{{ t.tagCode }} · {{ t.category }}</div>
              </td>
              <td class="px-4 py-3">
                <span class="inline-flex rounded-full px-2 py-0.5 text-xs font-medium" :class="polarityClass(t.polarity)">
                  {{ POLARITY_LABEL[t.polarity] || t.polarity }}
                </span>
                <span class="ml-1.5 text-xs text-muted-foreground">{{ t.scope }}</span>
              </td>
              <td class="px-4 py-3 font-mono text-xs">
                <div>{{ t.defaultScoreDelta >= 0 ? `+${t.defaultScoreDelta}` : t.defaultScoreDelta }}</div>
                <div v-if="t.decayHalfLifeDays" class="text-amber-600">半衰期 {{ t.decayHalfLifeDays }} 天</div>
              </td>
              <td class="px-4 py-3">
                <div v-if="t.contextRules && t.contextRules.length" class="space-y-1">
                  <div
                    v-for="(r, idx) in t.contextRules"
                    :key="idx"
                    class="inline-flex items-center gap-1 rounded bg-sky-50 px-2 py-0.5 text-xs text-sky-800 mr-1"
                  >
                    <Sparkles class="h-3 w-3" />
                    <span>{{ Object.entries(r.when).map(([k, v]) => `${DIMENSION_OPTIONS[k]?.label || k}=${v.join('/')}`).join(' & ') }}</span>
                    <span class="font-semibold">{{ r.scoreDelta >= 0 ? `+${r.scoreDelta}` : r.scoreDelta }}</span>
                    <span v-if="r.badge" class="text-sky-600">「{{ r.badge }}」</span>
                  </div>
                </div>
                <span v-else class="text-xs text-muted-foreground">-</span>
              </td>
              <td class="px-4 py-3">
                <Badge :variant="t.enabled ? 'default' : 'secondary'">{{ t.enabled ? '启用' : '停用' }}</Badge>
              </td>
              <td class="px-4 py-3 text-right">
                <div class="inline-flex gap-1">
                  <Button variant="ghost" size="sm" @click="openEdit(t)">
                    <Edit3 class="h-3.5 w-3.5" />
                  </Button>
                  <Button variant="ghost" size="sm" @click="removeTag(t)">
                    <Trash2 class="h-3.5 w-3.5 text-destructive" />
                  </Button>
                </div>
              </td>
            </tr>
            <tr v-if="!loading && tags.length === 0">
              <td colspan="6" class="py-10 text-center text-muted-foreground">暂无标签</td>
            </tr>
          </tbody>
        </table>
      </div>
    </Card>

    <!-- Tag Editor Modal -->
    <div v-if="showEditor" class="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4">
      <Card class="max-h-[90vh] w-full max-w-2xl overflow-y-auto p-6 space-y-4">
        <div class="flex items-center justify-between border-b pb-3">
          <h2 class="text-lg font-semibold">{{ editingId ? '编辑标签' : '新增标签' }}</h2>
          <Button variant="ghost" size="sm" @click="showEditor = false"><X class="h-4 w-4" /></Button>
        </div>

        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-xs font-medium">标签编码</label>
            <Input v-model="form.tagCode" placeholder="如 GRADE_5A / INDOOR" :disabled="Boolean(editingId)" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">标签名称</label>
            <Input v-model="form.tagName" placeholder="如 5A景区 / 室内" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">作用域</label>
            <select v-model="form.scope" class="h-9 w-full rounded-md border bg-background px-3 text-sm">
              <option value="POI">景点 (POI)</option>
              <option value="CITY">城市 (CITY)</option>
              <option value="BOTH">通用 (BOTH)</option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">极性</label>
            <select v-model="form.polarity" class="h-9 w-full rounded-md border bg-background px-3 text-sm">
              <option value="POSITIVE">正向亮点 (POSITIVE)</option>
              <option value="NEUTRAL">客观属性 (NEUTRAL)</option>
              <option value="NEGATIVE_SOFT">负面避坑 (NEGATIVE_SOFT)</option>
              <option value="HARD_BLOCK">硬性闭馆 (HARD_BLOCK)</option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">默认分值增减</label>
            <Input v-model.number="form.defaultScoreDelta" type="number" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">半衰期天数（留空不衰减）</label>
            <Input v-model="form.decayHalfLifeDays" type="number" placeholder="网红热度推荐 60" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">分组分类</label>
            <Input v-model="form.category" placeholder="LEVEL / SPACE / TIME / RISK / BLOCK" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium">色系</label>
            <select v-model="form.badgeColor" class="h-9 w-full rounded-md border bg-background px-3 text-sm">
              <option value="emerald">翠绿 (emerald)</option>
              <option value="sky">天蓝 (sky)</option>
              <option value="amber">琥珀 (amber)</option>
              <option value="rose">玫红 (rose)</option>
              <option value="slate">灰蓝 (slate)</option>
            </select>
          </div>
        </div>

        <div>
          <label class="mb-1 block text-xs font-medium">同义词（逗号分隔）</label>
          <Input v-model="form.synonymsText" placeholder="如 室内, 展馆, 不怕雨" />
        </div>

        <div class="space-y-2 rounded-lg border p-3 bg-muted/20">
          <div class="flex items-center justify-between">
            <span class="text-xs font-semibold">场景联动规则</span>
            <Button variant="outline" size="sm" @click="addRule">
              <Plus class="h-3.5 w-3.5" />
              <span>添加规则</span>
            </Button>
          </div>
          <div v-for="(rule, idx) in form.rules" :key="idx" class="rounded-md border bg-background p-3 space-y-2">
            <div class="flex items-center gap-2">
              <select
                v-model="rule.dimension"
                class="h-8 rounded-md border bg-background px-2 text-xs"
                @change="rule.values = []"
              >
                <option v-for="(opt, key) in DIMENSION_OPTIONS" :key="key" :value="key">{{ opt.label }}</option>
              </select>
              <Input v-model.number="rule.scoreDelta" type="number" class="h-8 w-24 text-xs" placeholder="分值" />
              <Input v-model="rule.badge" class="h-8 flex-1 text-xs" placeholder="动态展示签（选填，如 雨雪优选）" />
              <Button variant="ghost" size="sm" @click="form.rules.splice(idx, 1)">
                <Trash2 class="h-3.5 w-3.5 text-destructive" />
              </Button>
            </div>
            <div class="flex flex-wrap gap-1.5">
              <button
                v-for="v in DIMENSION_OPTIONS[rule.dimension]?.values || []"
                :key="v.code"
                type="button"
                class="rounded-full border px-2.5 py-0.5 text-xs transition"
                :class="
                  rule.values.includes(v.code)
                    ? 'border-primary bg-primary text-primary-foreground'
                    : 'bg-background text-muted-foreground hover:bg-accent'
                "
                @click="toggleRuleValue(rule, v.code)"
              >
                {{ v.label }}
              </button>
            </div>
          </div>
        </div>

        <div class="flex items-center justify-between pt-2">
          <label class="flex items-center gap-2 text-sm">
            <Switch v-model:checked="form.enabled" />
            <span>启用标签</span>
          </label>
          <div class="flex gap-2">
            <Button variant="outline" @click="showEditor = false">取消</Button>
            <Button :disabled="saving" @click="save">
              <Save class="h-4 w-4" />
              <span>{{ saving ? '保存中...' : '保存' }}</span>
            </Button>
          </div>
        </div>
      </Card>
    </div>
  </div>
</template>
