import { defineStore } from 'pinia'
import { ref } from 'vue'

export interface WorkspaceTab {
  path: string
  title: string
  affix?: boolean
}

export const useAppStore = defineStore('app', () => {
  const sidebarCollapsed = ref(false)
  const sidebarTheme = ref<'dark' | 'light'>('dark')
  const refreshKey = ref(0)

  const tabs = ref<WorkspaceTab[]>([
    { path: '/', title: '总览仪表盘', affix: true }
  ])

  function toggleSidebar() {
    sidebarCollapsed.value = !sidebarCollapsed.value
  }

  function toggleSidebarTheme() {
    sidebarTheme.value = sidebarTheme.value === 'dark' ? 'light' : 'dark'
  }

  function triggerRefresh() {
    refreshKey.value++
  }

  function visitRoute(path: string, title: string) {
    if (!path || path === '/login') return
    const existing = tabs.value.find((t) => t.path === path)
    if (existing) {
      if (title && existing.title !== title) existing.title = title
      return
    }
    tabs.value.push({ path, title: title || '页面', affix: path === '/' })
  }

  function closeTab(path: string): string | null {
    const idx = tabs.value.findIndex((t) => t.path === path)
    if (idx === -1 || tabs.value[idx].affix) return null
    tabs.value.splice(idx, 1)
    const fallback = tabs.value[Math.max(0, idx - 1)] || tabs.value[0]
    return fallback?.path ?? '/'
  }

  function closeOtherTabs(keepPath: string) {
    tabs.value = tabs.value.filter((t) => t.affix || t.path === keepPath)
  }

  function closeAllTabs() {
    tabs.value = tabs.value.filter((t) => t.affix)
  }

  return {
    sidebarCollapsed,
    sidebarTheme,
    refreshKey,
    tabs,
    toggleSidebar,
    toggleSidebarTheme,
    triggerRefresh,
    visitRoute,
    closeTab,
    closeOtherTabs,
    closeAllTabs
  }
})
