<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  LayoutDashboard,
  Building2,
  Palette,
  Image as ImageIcon,
  MapPin,
  TrainFront,
  ShieldAlert,
  Flag,
  Cpu,
  Bot,
  LogOut,
  Compass,
  Landmark,
  Tags,
  Activity,
  CloudSun
} from 'lucide-vue-next'
import { setAccessToken } from '@/lib/api'
import Button from '@/components/ui/Button.vue'

const route = useRoute()
const router = useRouter()

const isPublic = computed(() => Boolean(route.meta.public))

const navItems = [
  { to: '/', label: '概览', icon: LayoutDashboard },
  { to: '/cities', label: '城市中心', icon: Building2 },
  { to: '/weather', label: '天气中心', icon: CloudSun },
  { to: '/pois', label: '景点管理', icon: Landmark },
  { to: '/tags', label: '标签与规则', icon: Tags },
  { to: '/ai-traces', label: 'AI 问答追踪', icon: Activity },
  { to: '/themes', label: '旅程主题', icon: Palette },
  { to: '/banners', label: '首页横幅', icon: ImageIcon },
  { to: '/kb', label: '城市知识库', icon: MapPin },
  { to: '/hubs', label: '交通枢纽', icon: TrainFront },
  { to: '/intelligence', label: '风控与预算', icon: ShieldAlert },
  { to: '/feedback', label: '用户纠错', icon: Flag },
  { to: '/skills', label: 'AI 技能', icon: Cpu },
  { to: '/ai-models', label: 'AI 模型', icon: Bot }
]

function logout() {
  setAccessToken(null)
  router.push('/login')
}
</script>

<template>
  <div v-if="isPublic" class="min-h-screen bg-background">
    <router-view />
  </div>

  <div v-else class="flex min-h-screen bg-background">
    <aside class="flex w-60 flex-col border-r bg-card px-3 py-5">
      <div class="mb-6 flex items-center gap-2.5 px-3">
        <div class="flex h-8 w-8 items-center justify-center rounded-lg bg-primary text-primary-foreground">
          <Compass class="h-4 w-4" />
        </div>
        <span class="text-base font-semibold tracking-tight">轻旅后台</span>
      </div>

      <nav class="flex-1 space-y-1">
        <router-link
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors"
          :class="
            route.path === item.to
              ? 'bg-primary text-primary-foreground shadow-sm'
              : 'text-muted-foreground hover:bg-accent hover:text-foreground'
          "
        >
          <component :is="item.icon" class="h-4 w-4" />
          <span>{{ item.label }}</span>
        </router-link>
      </nav>

      <div class="border-t pt-3">
        <Button variant="ghost" class="w-full justify-start text-muted-foreground" @click="logout">
          <LogOut class="h-4 w-4" />
          <span>退出登录</span>
        </Button>
      </div>
    </aside>

    <main class="flex-1 overflow-y-auto p-6 lg:p-8">
      <div class="mx-auto max-w-6xl">
        <router-view />
      </div>
    </main>
  </div>
</template>
