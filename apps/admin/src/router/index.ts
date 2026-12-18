import { createRouter, createWebHashHistory } from 'vue-router'
import { getAccessToken } from '@/lib/api'
import LoginView from '@/views/LoginView.vue'
import DashboardView from '@/views/DashboardView.vue'
import CitiesView from '@/views/CitiesView.vue'
import CityDetailView from '@/views/CityDetailView.vue'
import ThemesView from '@/views/ThemesView.vue'
import BannersView from '@/views/BannersView.vue'
import KnowledgeBaseView from '@/views/KnowledgeBaseView.vue'
import HubsView from '@/views/HubsView.vue'
import IntelligenceView from '@/views/IntelligenceView.vue'
import FeedbackView from '@/views/FeedbackView.vue'
import SkillsView from '@/views/SkillsView.vue'
import AiModelsView from '@/views/AiModelsView.vue'
import PoisView from '@/views/PoisView.vue'
import TagsView from '@/views/TagsView.vue'
import AiTracesView from '@/views/AiTracesView.vue'
import WeatherView from '@/views/WeatherView.vue'
import SchedulerView from '@/views/SchedulerView.vue'
import ProposalReviewView from '@/views/ProposalReviewView.vue'
import ClassicRoutesView from '@/views/ClassicRoutesView.vue'
import ErrorLogsView from '@/views/ErrorLogsView.vue'
import StorageConfigView from '@/views/StorageConfigView.vue'
import SocialModerationView from '@/views/SocialModerationView.vue'

export const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/login', name: 'login', component: LoginView, meta: { public: true, title: '登录' } },
    { path: '/', name: 'dashboard', component: DashboardView, meta: { title: '总览仪表盘', group: '工作台' } },
    { path: '/cities', name: 'cities', component: CitiesView, meta: { title: '城市中心', group: '地理与知识资产' } },
    { path: '/cities/:id', name: 'city-detail', component: CityDetailView, meta: { title: '城市详情', group: '地理与知识资产' } },
    { path: '/weather', name: 'weather', component: WeatherView, meta: { title: '天气看板', group: '地理与知识资产' } },
    { path: '/pois', name: 'pois', component: PoisView, meta: { title: '景点管理', group: '地理与知识资产' } },
    { path: '/classic-routes', name: 'classic-routes', component: ClassicRoutesView, meta: { title: '经典环线与锚点', group: '地理与知识资产' } },
    { path: '/hubs', name: 'hubs', component: HubsView, meta: { title: '交通枢纽', group: '地理与知识资产' } },
    { path: '/tags', name: 'tags', component: TagsView, meta: { title: '标签与规则', group: '地理与知识资产' } },
    { path: '/kb', name: 'kb', component: KnowledgeBaseView, meta: { title: '城市攻略库', group: '地理与知识资产' } },
    { path: '/themes', name: 'themes', component: ThemesView, meta: { title: '旅程主题', group: '运营与风控' } },
    { path: '/banners', name: 'banners', component: BannersView, meta: { title: '首页横幅', group: '运营与风控' } },
    { path: '/intelligence', name: 'intelligence', component: IntelligenceView, meta: { title: '风控与预算', group: '运营与风控' } },
    { path: '/feedback', name: 'feedback', component: FeedbackView, meta: { title: '用户纠错', group: '运营与风控' } },
    { path: '/proposals', name: 'proposals', component: ProposalReviewView, meta: { title: '变更 Diff 审核', group: '自动化与审核' } },
    { path: '/scheduler', name: 'scheduler', component: SchedulerView, meta: { title: '定时任务调度', group: '自动化与审核' } },
    { path: '/storage', name: 'storage', component: StorageConfigView, meta: { title: '资源存储配置', group: '自动化与审核' } },
    { path: '/social', name: 'social', component: SocialModerationView, meta: { title: '社区动态与举报', group: '自动化与审核' } },
    { path: '/ai-traces', name: 'ai-traces', component: AiTracesView, meta: { title: 'AI 问答追踪', group: 'AI 引擎管理' } },
    { path: '/error-logs', name: 'error-logs', component: ErrorLogsView, meta: { title: '错误监控', group: 'AI 引擎管理' } },
    { path: '/skills', name: 'skills', component: SkillsView, meta: { title: 'AI 技能', group: 'AI 引擎管理' } },
    { path: '/ai-models', name: 'ai-models', component: AiModelsView, meta: { title: 'AI 模型', group: 'AI 引擎管理' } }
  ]
})

router.beforeEach((to) => {
  if (!to.meta.public && !getAccessToken()) {
    return { name: 'login' }
  }
  return true
})
