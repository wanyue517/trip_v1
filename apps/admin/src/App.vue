<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  LayoutDashboard,
  Building2,
  CloudSun,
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
  ChevronRight,
  Clock,
  ClipboardCheck,
  Route,
  Bug
} from 'lucide-vue-next'
import { getApiBaseUrl, setAccessToken } from '@/lib/api'
import { loadSystemDicts } from '@/lib/dict'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'

const route = useRoute()
const router = useRouter()

const isPublic = computed(() => Boolean(route.meta.public))

interface NavGroup {
  title: string
  items: { to: string; label: string; icon: unknown }[]
}

const navGroups: NavGroup[] = [
  {
    title: '工作台',
    items: [
      { to: '/', label: '总览仪表盘', icon: LayoutDashboard }
    ]
  },
  {
    title: '地理与知识资产',
    items: [
      { to: '/cities', label: '城市中心', icon: Building2 },
      { to: '/weather', label: '天气看板', icon: CloudSun },
      { to: '/pois', label: '景点管理', icon: Landmark },
      { to: '/classic-routes', label: '经典环线与锚点', icon: Route },
      { to: '/hubs', label: '交通枢纽', icon: TrainFront },
      { to: '/tags', label: '标签与规则', icon: Tags },
      { to: '/kb', label: '城市攻略库', icon: MapPin }
    ]
  },
  {
    title: '运营与风控',
    items: [
      { to: '/themes', label: '旅程主题', icon: Palette },
      { to: '/banners', label: '首页横幅', icon: ImageIcon },
      { to: '/intelligence', label: '风控与预算', icon: ShieldAlert },
      { to: '/feedback', label: '用户纠错', icon: Flag }
    ]
  },
  {
    title: '自动化与审核',
    items: [
      { to: '/proposals', label: '变更 Diff 审核', icon: ClipboardCheck },
      { to: '/scheduler', label: '定时任务调度', icon: Clock }
    ]
  },
  {
    title: 'AI 引擎管理',
    items: [
      { to: '/ai-traces', label: 'AI 问答追踪', icon: Activity },
      { to: '/error-logs', label: '错误监控', icon: Bug },
      { to: '/skills', label: 'AI 技能', icon: Cpu },
      { to: '/ai-models', label: 'AI 模型', icon: Bot }
    ]
  }
]

const allNavItems = navGroups.flatMap((g) => g.items)

const currentNavLabel = computed(() => {
  if (route.path.startsWith('/cities/')) return '城市详情'
  return allNavItems.find((i) => i.to === route.path)?.label ?? '控制台'
})

const apiHostLabel = computed(() => {
  const base = getApiBaseUrl()
  if (base.includes('127.0.0.1') || base.includes('localhost')) return '本地环境'
  return '线上环境'
})

function isActive(to: string) {
  if (to === '/') return route.path === '/'
  return route.path === to || route.path.startsWith(to + '/')
}

function logout() {
  setAccessToken(null)
  router.push('/login')
}

onMounted(() => {
  loadSystemDicts()
})
</script>

<template>
  <div v-if="isPublic" class="min-h-screen bg-background">
    <router-view />
  </div>

  <!-- Standard Fixed Sidebar + Fixed Top Header + Independently Scrollable Workspace -->
  <div v-else class="flex h-screen w-screen overflow-hidden bg-muted/20">
    <!-- Fixed Left Sidebar -->
    <aside class="flex h-full w-60 shrink-0 flex-col border-r bg-card">
      <div class="flex h-14 shrink-0 items-center gap-2.5 border-b px-4">
        <div class="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground">
          <Compass class="h-4 w-4" />
        </div>
        <div class="min-w-0">
          <div class="truncate text-sm font-semibold tracking-tight">轻旅数据控制台</div>
          <div class="truncate text-[11px] text-muted-foreground">Trip Admin V2</div>
        </div>
      </div>

      <nav class="flex-1 space-y-5 overflow-y-auto px-3 py-4">
        <div v-for="group in navGroups" :key="group.title" class="space-y-1">
          <div class="px-3 pb-1 text-[11px] font-medium uppercase tracking-wider text-muted-foreground/80">
            {{ group.title }}
          </div>
          <router-link
            v-for="item in group.items"
            :key="item.to"
            :to="item.to"
            class="flex items-center gap-2.5 whitespace-nowrap rounded-lg px-3 py-2 text-sm font-medium transition-colors"
            :class="
              isActive(item.to)
                ? 'bg-primary text-primary-foreground shadow-sm'
                : 'text-muted-foreground hover:bg-accent hover:text-foreground'
            "
          >
            <component :is="item.icon" class="h-4 w-4 shrink-0" />
            <span class="truncate">{{ item.label }}</span>
          </router-link>
        </div>
      </nav>
    </aside>

    <!-- Right Workspace Column -->
    <div class="flex h-full min-w-0 flex-1 flex-col overflow-hidden">
      <!-- Fixed Top Header -->
      <header class="flex h-14 shrink-0 items-center justify-between border-b bg-card px-6">
        <div class="flex items-center gap-2 text-sm">
          <span class="text-muted-foreground">轻旅控制台</span>
          <ChevronRight class="h-3.5 w-3.5 text-muted-foreground/60" />
          <span class="font-semibold text-foreground">{{ currentNavLabel }}</span>
        </div>

        <div class="flex items-center gap-3">
          <Badge variant="outline" class="font-normal text-muted-foreground">
            {{ apiHostLabel }}
          </Badge>
          <div class="h-4 w-px bg-border" />
          <Button variant="ghost" size="sm" class="h-8 gap-1.5 text-muted-foreground hover:text-foreground" @click="logout">
            <LogOut class="h-3.5 w-3.5" />
            <span>退出</span>
          </Button>
        </div>
      </header>

      <!-- Independently Scrollable Main Content -->
      <main class="flex-1 overflow-y-auto p-6">
        <div class="mx-auto max-w-[1440px]">
          <router-view />
        </div>
      </main>
    </div>
  </div>
</template>
