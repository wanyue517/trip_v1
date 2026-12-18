<script setup lang="ts">
import { computed, h, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  DashboardOutlined,
  BankOutlined,
  CloudOutlined,
  EnvironmentOutlined,
  ForkOutlined,
  CarOutlined,
  TagsOutlined,
  ReadOutlined,
  SkinOutlined,
  PictureOutlined,
  SafetyCertificateOutlined,
  FlagOutlined,
  AuditOutlined,
  ClockCircleOutlined,
  CloudServerOutlined,
  CommentOutlined,
  MonitorOutlined,
  BugOutlined,
  ApiOutlined,
  RobotOutlined,
  MenuFoldOutlined,
  MenuUnfoldOutlined,
  ReloadOutlined,
  LogoutOutlined,
  DownOutlined,
  CloseOutlined,
  CompassOutlined,
  BulbOutlined
} from '@ant-design/icons-vue'
import type { ItemType } from 'ant-design-vue'
import { getApiBaseUrl, setAccessToken } from '@/lib/api'
import { useAppStore } from '@/stores/app'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()

const menuItems: ItemType[] = [
  {
    key: '/',
    icon: () => h(DashboardOutlined),
    label: '总览仪表盘'
  },
  {
    key: 'grp-geo',
    type: 'group',
    label: '地理与知识资产',
    children: [
      { key: '/cities', icon: () => h(BankOutlined), label: '城市中心' },
      { key: '/pois', icon: () => h(EnvironmentOutlined), label: '景点管理' },
      { key: '/classic-routes', icon: () => h(ForkOutlined), label: '经典环线与锚点' },
      { key: '/hubs', icon: () => h(CarOutlined), label: '交通枢纽' },
      { key: '/weather', icon: () => h(CloudOutlined), label: '天气看板' },
      { key: '/tags', icon: () => h(TagsOutlined), label: '标签与规则' },
      { key: '/kb', icon: () => h(ReadOutlined), label: '城市攻略库' }
    ]
  },
  {
    key: 'grp-ops',
    type: 'group',
    label: '运营与风控',
    children: [
      { key: '/themes', icon: () => h(SkinOutlined), label: '旅程主题' },
      { key: '/banners', icon: () => h(PictureOutlined), label: '首页横幅' },
      { key: '/intelligence', icon: () => h(SafetyCertificateOutlined), label: '风控与预算' },
      { key: '/feedback', icon: () => h(FlagOutlined), label: '用户纠错' }
    ]
  },
  {
    key: 'grp-auto',
    type: 'group',
    label: '自动化与审核',
    children: [
      { key: '/proposals', icon: () => h(AuditOutlined), label: '变更 Diff 审核' },
      { key: '/scheduler', icon: () => h(ClockCircleOutlined), label: '定时任务调度' },
      { key: '/storage', icon: () => h(CloudServerOutlined), label: '资源存储配置' },
      { key: '/social', icon: () => h(CommentOutlined), label: '社区动态与举报' }
    ]
  },
  {
    key: 'grp-ai',
    type: 'group',
    label: 'AI 引擎管理',
    children: [
      { key: '/ai-traces', icon: () => h(MonitorOutlined), label: 'AI 问答追踪' },
      { key: '/error-logs', icon: () => h(BugOutlined), label: '错误监控' },
      { key: '/skills', icon: () => h(ApiOutlined), label: 'AI 技能' },
      { key: '/ai-models', icon: () => h(RobotOutlined), label: 'AI 模型' }
    ]
  }
]

const selectedKeys = computed(() => {
  if (route.path.startsWith('/cities/')) return ['/cities']
  return [route.path]
})

const currentTitle = computed(() => String(route.meta.title || '控制台'))
const currentGroup = computed(() => String(route.meta.group || ''))

const apiHostLabel = computed(() => {
  const base = getApiBaseUrl()
  return base.includes('127.0.0.1') || base.includes('localhost') ? '本地环境' : '线上环境'
})

const isLocalEnv = computed(() => apiHostLabel.value === '本地环境')

watch(
  () => route.fullPath,
  () => {
    const title = route.path.startsWith('/cities/')
      ? `城市详情 #${route.params.id}`
      : String(route.meta.title || '控制台')
    appStore.visitRoute(route.path, title)
  },
  { immediate: true }
)

function onMenuClick(info: { key: string | number }) {
  const key = String(info.key)
  if (key.startsWith('/')) {
    router.push(key)
  }
}

function switchTab(path: string) {
  if (route.path !== path) {
    router.push(path)
  }
}

function handleCloseTab(path: string) {
  const next = appStore.closeTab(path)
  if (route.path === path && next) {
    router.push(next)
  }
}

function handleCloseOthers() {
  appStore.closeOtherTabs(route.path)
}

function handleCloseAll() {
  appStore.closeAllTabs()
  if (route.path !== '/') {
    router.push('/')
  }
}

function logout() {
  setAccessToken(null)
  router.push('/login')
}
</script>

<template>
  <a-layout class="h-screen w-screen overflow-hidden">
    <!-- Left Collapsible Vben Sidebar -->
    <a-layout-sider
      :collapsed="appStore.sidebarCollapsed"
      :theme="appStore.sidebarTheme"
      :width="224"
      :collapsed-width="64"
      collapsible
      :trigger="null"
      class="h-full overflow-hidden border-r"
      :class="appStore.sidebarTheme === 'dark' ? 'border-slate-800' : 'border-slate-200'"
    >
      <div class="flex h-full flex-col">
        <!-- Brand Header -->
        <div
          class="flex h-12 shrink-0 items-center gap-2.5 px-4 transition-all"
          :class="appStore.sidebarTheme === 'dark' ? 'border-b border-white/10 text-white' : 'border-b border-slate-200 text-slate-900'"
        >
          <div class="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-blue-600 text-white shadow-sm">
            <CompassOutlined class="text-base" />
          </div>
          <div v-if="!appStore.sidebarCollapsed" class="min-w-0 leading-tight">
            <div class="truncate text-sm font-semibold tracking-tight">轻旅数据控制台</div>
            <div
              class="truncate text-[11px]"
              :class="appStore.sidebarTheme === 'dark' ? 'text-slate-400' : 'text-slate-500'"
            >
              QingLv Admin
            </div>
          </div>
        </div>

        <!-- Menu -->
        <div class="flex-1 overflow-y-auto overflow-x-hidden py-1.5">
          <a-menu
            :selected-keys="selectedKeys"
            :theme="appStore.sidebarTheme"
            mode="inline"
            :items="menuItems"
            class="border-e-0"
            @click="onMenuClick"
          />
        </div>
      </div>
    </a-layout-sider>

    <!-- Right Workspace Column -->
    <a-layout class="flex h-full min-w-0 flex-1 flex-col overflow-hidden bg-[#f4f6f9]">
      <!-- Top Header -->
      <a-layout-header class="!flex !h-12 !items-center !justify-between border-b border-slate-200 !bg-white !px-4 !leading-none">
        <div class="flex items-center gap-3">
          <a-button type="text" size="small" @click="appStore.toggleSidebar()">
            <template #icon>
              <MenuUnfoldOutlined v-if="appStore.sidebarCollapsed" />
              <MenuFoldOutlined v-else />
            </template>
          </a-button>
          <a-breadcrumb>
            <a-breadcrumb-item>轻旅控制台</a-breadcrumb-item>
            <a-breadcrumb-item v-if="currentGroup">{{ currentGroup }}</a-breadcrumb-item>
            <a-breadcrumb-item>{{ currentTitle }}</a-breadcrumb-item>
          </a-breadcrumb>
        </div>

        <div class="flex items-center gap-2">
          <a-tooltip title="刷新当前页">
            <a-button type="text" size="small" @click="appStore.triggerRefresh()">
              <template #icon><ReloadOutlined /></template>
            </a-button>
          </a-tooltip>

          <a-tooltip :title="appStore.sidebarTheme === 'dark' ? '切换浅色侧栏' : '切换深色侧栏'">
            <a-button type="text" size="small" @click="appStore.toggleSidebarTheme()">
              <template #icon><BulbOutlined /></template>
            </a-button>
          </a-tooltip>

          <a-tag :color="isLocalEnv ? 'processing' : 'success'" class="!m-0">
            {{ apiHostLabel }}
          </a-tag>

          <a-divider type="vertical" />

          <a-button type="text" size="small" class="text-slate-600" @click="logout">
            <template #icon><LogoutOutlined /></template>
            退出
          </a-button>
        </div>
      </a-layout-header>

      <!-- Vben Signature Multi-Tab Bar -->
      <div class="flex h-9 shrink-0 items-center justify-between border-b border-slate-200 bg-white px-3">
        <div class="flex min-w-0 flex-1 items-center gap-1 overflow-x-auto py-1">
          <div
            v-for="tab in appStore.tabs"
            :key="tab.path"
            class="group inline-flex shrink-0 cursor-pointer items-center gap-1.5 rounded px-2.5 py-1 text-xs font-medium transition-colors"
            :class="
              route.path === tab.path
                ? 'bg-blue-50 text-blue-600 ring-1 ring-inset ring-blue-200'
                : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
            "
            @click="switchTab(tab.path)"
          >
            <span class="max-w-[140px] truncate">{{ tab.title }}</span>
            <CloseOutlined
              v-if="!tab.affix"
              class="text-[10px] opacity-50 transition-opacity hover:opacity-100"
              @click.stop="handleCloseTab(tab.path)"
            />
          </div>
        </div>

        <a-dropdown placement="bottomRight">
          <a-button type="text" size="small" class="shrink-0 text-xs text-slate-500">
            <DownOutlined />
          </a-button>
          <template #overlay>
            <a-menu>
              <a-menu-item key="refresh" @click="appStore.triggerRefresh()">刷新当前页</a-menu-item>
              <a-menu-item key="others" @click="handleCloseOthers">关闭其他页签</a-menu-item>
              <a-menu-item key="all" @click="handleCloseAll">关闭全部页签</a-menu-item>
            </a-menu>
          </template>
        </a-dropdown>
      </div>

      <!-- Scrollable Workspace Content -->
      <a-layout-content class="flex-1 overflow-y-auto p-4">
        <div class="mx-auto max-w-[1560px]">
          <router-view :key="`${appStore.refreshKey}:${route.fullPath}`" />
        </div>
      </a-layout-content>
    </a-layout>
  </a-layout>
</template>
