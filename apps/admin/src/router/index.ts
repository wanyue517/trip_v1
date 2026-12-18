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

export const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    { path: '/login', name: 'login', component: LoginView, meta: { public: true } },
    { path: '/', name: 'dashboard', component: DashboardView },
    { path: '/cities', name: 'cities', component: CitiesView },
    { path: '/cities/:id', name: 'city-detail', component: CityDetailView },
    { path: '/weather', name: 'weather', component: WeatherView },
    { path: '/classic-routes', name: 'classic-routes', component: ClassicRoutesView },
    { path: '/scheduler', name: 'scheduler', component: SchedulerView },
    { path: '/proposals', name: 'proposals', component: ProposalReviewView },
    { path: '/pois', name: 'pois', component: PoisView },
    { path: '/tags', name: 'tags', component: TagsView },
    { path: '/ai-traces', name: 'ai-traces', component: AiTracesView },
    { path: '/error-logs', name: 'error-logs', component: ErrorLogsView },
    { path: '/themes', name: 'themes', component: ThemesView },
    { path: '/banners', name: 'banners', component: BannersView },
    { path: '/kb', name: 'kb', component: KnowledgeBaseView },
    { path: '/hubs', name: 'hubs', component: HubsView },
    { path: '/intelligence', name: 'intelligence', component: IntelligenceView },
    { path: '/feedback', name: 'feedback', component: FeedbackView },
    { path: '/skills', name: 'skills', component: SkillsView },
    { path: '/ai-models', name: 'ai-models', component: AiModelsView }
  ]
})

router.beforeEach((to) => {
  if (!to.meta.public && !getAccessToken()) {
    return { name: 'login' }
  }
  return true
})
