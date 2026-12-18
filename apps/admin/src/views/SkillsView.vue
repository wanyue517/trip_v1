<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi, type SkillDescriptor } from '@/lib/api'
import { dictLabel, dictVariant } from '@/lib/dict'
import Card from '@/components/ui/Card.vue'
import Badge from '@/components/ui/Badge.vue'
import Switch from '@/components/ui/Switch.vue'
import Input from '@/components/ui/Input.vue'

const skills = ref<SkillDescriptor[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    skills.value = await adminApi.listSkills()
  } finally {
    loading.value = false
  }
}

async function toggle(skill: SkillDescriptor, enabled: boolean) {
  const updated = await adminApi.updateSkill(skill.skillId, { enabled })
  skill.enabled = updated.enabled
}

async function updatePriority(skill: SkillDescriptor, raw: string) {
  const priority = Number(raw)
  if (Number.isNaN(priority)) return
  const updated = await adminApi.updateSkill(skill.skillId, { priority })
  skill.priority = updated.priority
}

onMounted(load)
</script>

<template>
  <div class="space-y-6">
    <h1 class="text-2xl font-semibold tracking-tight">AI 技能</h1>

    <a-spin :spinning="loading">
    <Card class="overflow-hidden">
      <table class="w-full text-left text-sm">
        <thead class="border-b bg-muted/50 text-xs text-muted-foreground">
          <tr>
            <th class="px-4 py-3 font-medium">技能</th>
            <th class="px-4 py-3 font-medium">分类</th>
            <th class="px-4 py-3 font-medium">优先级</th>
            <th class="px-4 py-3 text-right font-medium">状态</th>
          </tr>
        </thead>
        <tbody class="divide-y">
          <tr v-for="s in skills" :key="s.skillId" class="hover:bg-muted/30">
            <td class="px-4 py-3">
              <div class="font-medium">{{ s.displayName }}</div>
              <div class="font-mono text-xs text-muted-foreground">{{ s.skillId }}</div>
            </td>
            <td class="px-4 py-3">
              <Badge :variant="dictVariant('SKILL_CATEGORY', s.category)">
                {{ dictLabel('SKILL_CATEGORY', s.category) }}
              </Badge>
            </td>
            <td class="px-4 py-3">
              <Input
                :model-value="s.priority"
                type="number"
                class="h-8 w-20"
                @update:model-value="updatePriority(s, $event)"
              />
            </td>
            <td class="px-4 py-3 text-right">
              <Switch :checked="s.enabled" @update:checked="toggle(s, $event)" />
            </td>
          </tr>
        </tbody>
      </table>
    </Card>
    </a-spin>
  </div>
</template>
