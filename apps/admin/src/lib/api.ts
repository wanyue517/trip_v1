export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export interface AuthSession {
  accessToken: string
  refreshToken: string
  user: {
    userId: string
    username: string
    nickname: string
  }
}

export interface SystemCapabilities {
  llmEnabled: boolean
  amapEnabled: boolean
  storageMode?: string
  [key: string]: unknown
}

export interface HomeBanner {
  id: number | string
  title: string
  subtitle?: string
  imageUrl?: string
  gradientStart?: string
  gradientEnd?: string
  actionPrompt: string
  sortOrder: number
  enabled: boolean
  createdAt?: string
}

export interface KbGuideEntry {
  entryId: string
  cityCode: string
  cityName: string
  category: 'SPOT' | 'FOOD' | 'REST' | 'HOTEL_ZONE' | string
  title: string
  summary?: string
  priceRange?: string
  transitConvenience?: string
  ticketInfo?: string
  openHoursStatus?: string
  durationMin: number
  latitude?: number
  longitude?: number
  recommended: boolean
  sortOrder: number
  source?: string
  enabled: boolean
}

export interface KbFeedbackItem {
  id: number | string
  poiId?: number | string
  cityName: string
  poiTitle: string
  userId?: number | string
  feedbackType: string
  detail?: string
  status: 'PENDING' | 'RESOLVED' | 'IGNORED' | string
  createdAt?: string
  resolvedAt?: string
}

export interface SkillDescriptor {
  skillId: string
  displayName: string
  category: string
  enabled: boolean
  priority: number
  routerDescription: string
}

export interface AiModelConfigItem {
  id: string
  configName: string
  provider: string
  baseUrl: string
  apiKeyMasked: string
  modelName: string
  timeoutSeconds: number
  temperature: number
  active: boolean
  remark?: string
  updatedAt?: string
}

export interface AiModelTestResult {
  success: boolean
  latencyMs: number
  modelName: string
  replyPreview?: string
  errorMessage?: string
}

export interface CityHubItem {
  id: number | string
  cityCode: string
  cityName: string
  hubName: string
  hubType: 'HSR' | 'TRAIN' | 'AIRPORT' | 'BUS' | string
  hubTier: 'CORE' | 'MAIN' | 'SUBURB' | string
  latitude: number
  longitude: number
  distanceToCenterKm: number
  metroLines?: string
  metroMinutes: number
  metroCost: number
  taxiMinutes: number
  taxiCost: number
  recommended: boolean
  enabled: boolean
}

export interface CityCostProfileItem {
  id: number | string
  cityName: string
  hotelMin: number
  hotelMax: number
  foodDailyMin: number
  foodDailyMax: number
  ticketDailyMin: number
  ticketDailyMax: number
  localTransitDaily: number
  sampleCount: number
  source: string
}

export interface DynamicAdvisoryItem {
  id: number | string
  cityId?: number | string
  targetType: string
  cityName: string
  targetName: string
  advisoryType: string
  severity: string
  scorePenalty: number
  summary: string
  source: string
  validFrom: string
  validUntil: string
  enabled: boolean
}

export interface CityProfileItem {
  id: number | string
  cityCode: string
  cityName: string
  province: string
  region?: string
  adcode?: string
  latitude?: number
  longitude?: number
  cityTier?: string
  popularScore: number
  recommendedDaysMin: number
  recommendedDaysMax: number
  intro?: string
  coverImageUrl?: string
  enabled: boolean
}

export interface CityAggregateVO {
  city: CityProfileItem
  hubs: CityHubItem[]
  guides: KbGuideEntry[]
  costProfile: CityCostProfileItem
  advisories: DynamicAdvisoryItem[]
}

export interface TripThemeItem {
  id: number | string
  themeCode: string
  themeName: string
  subtitle?: string
  minMatchCount: number
  priority: number
  illustrationUrl?: string
  coverImageUrl?: string
  accentColor: string
  enabled: boolean
}

export interface AdminThemeRow {
  theme: TripThemeItem
  cityIds: Array<number | string>
}

const TOKEN_KEY = 'trip_admin_token'
const BASE_URL_KEY = 'trip_admin_base_url'
const DEFAULT_BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined) || 'https://trip.prixz.fun'

export function getApiBaseUrl(): string {
  return (localStorage.getItem(BASE_URL_KEY) || DEFAULT_BASE_URL).replace(/\/+$/, '')
}

export function setApiBaseUrl(url: string) {
  localStorage.setItem(BASE_URL_KEY, url.trim().replace(/\/+$/, ''))
}

export function getAccessToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

export function setAccessToken(token: string | null) {
  if (token) {
    localStorage.setItem(TOKEN_KEY, token)
  } else {
    localStorage.removeItem(TOKEN_KEY)
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = getAccessToken()
  const headers = new Headers(init.headers)
  headers.set('Content-Type', 'application/json')
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }

  const res = await fetch(`${getApiBaseUrl()}${path}`, {
    ...init,
    headers
  })

  if (res.status === 401) {
    setAccessToken(null)
    window.location.hash = '#/login'
    throw new Error('登录已失效')
  }

  const json = (await res.json()) as ApiResponse<T>
  if (!res.ok || json.code !== 0) {
    throw new Error(json.message || `请求失败 (${res.status})`)
  }
  return json.data
}

export const adminApi = {
  login(username: string, password: string) {
    return request<AuthSession>('/api/v1/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password })
    })
  },

  capabilities() {
    return request<SystemCapabilities>('/api/v1/system/capabilities')
  },

  listBanners() {
    return request<HomeBanner[]>('/api/v1/admin/banners')
  },

  createBanner(payload: Partial<HomeBanner>) {
    return request<HomeBanner>('/api/v1/admin/banners', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  updateBanner(id: number | string, payload: Partial<HomeBanner>) {
    return request<HomeBanner>(`/api/v1/admin/banners/${id}`, {
      method: 'PATCH',
      body: JSON.stringify(payload)
    })
  },

  deleteBanner(id: number | string) {
    return request<void>(`/api/v1/admin/banners/${id}`, {
      method: 'DELETE'
    })
  },

  listKbEntries(cityCode?: string, category?: string) {
    const params = new URLSearchParams()
    if (cityCode) params.set('cityCode', cityCode)
    if (category) params.set('category', category)
    const qs = params.toString()
    return request<KbGuideEntry[]>(`/api/v1/admin/kb/city-guides${qs ? `?${qs}` : ''}`)
  },

  importKbEntries(entries: Array<Partial<KbGuideEntry>>) {
    return request<KbGuideEntry[]>('/api/v1/admin/kb/city-guides/import', {
      method: 'POST',
      body: JSON.stringify({ entries })
    })
  },

  deleteKbEntry(entryId: string) {
    return request<void>(`/api/v1/admin/kb/city-guides/${entryId}`, {
      method: 'DELETE'
    })
  },

  listFeedback(status?: string) {
    const qs = status ? `?status=${encodeURIComponent(status)}` : ''
    return request<KbFeedbackItem[]>(`/api/v1/admin/feedback${qs}`)
  },

  reviewFeedback(id: number | string, status: 'RESOLVED' | 'IGNORED') {
    return request<KbFeedbackItem>(`/api/v1/admin/feedback/${id}`, {
      method: 'PATCH',
      body: JSON.stringify({ status })
    })
  },

  listSkills() {
    return request<SkillDescriptor[]>('/api/v1/admin/skills')
  },

  updateSkill(skillId: string, payload: { enabled?: boolean; priority?: number }) {
    return request<SkillDescriptor>(`/api/v1/admin/skills/${encodeURIComponent(skillId)}`, {
      method: 'PATCH',
      body: JSON.stringify(payload)
    })
  },

  listHubs(cityName?: string, hubType?: string) {
    const params = new URLSearchParams()
    if (cityName) params.set('cityName', cityName)
    if (hubType) params.set('hubType', hubType)
    const qs = params.toString()
    return request<CityHubItem[]>(`/api/v1/admin/hubs${qs ? `?${qs}` : ''}`)
  },

  importHubs(hubs: Array<Partial<CityHubItem>>) {
    return request<CityHubItem[]>('/api/v1/admin/hubs/import', {
      method: 'POST',
      body: JSON.stringify({ hubs })
    })
  },

  deleteHub(id: number | string) {
    return request<void>(`/api/v1/admin/hubs/${id}`, {
      method: 'DELETE'
    })
  },

  listCostProfiles() {
    return request<CityCostProfileItem[]>('/api/v1/admin/cost-profiles')
  },

  importCostProfiles(profiles: Array<Partial<CityCostProfileItem>>) {
    return request<CityCostProfileItem[]>('/api/v1/admin/cost-profiles/import', {
      method: 'POST',
      body: JSON.stringify({ profiles })
    })
  },

  deleteCostProfile(id: number | string) {
    return request<void>(`/api/v1/admin/cost-profiles/${id}`, {
      method: 'DELETE'
    })
  },

  listAdvisories(cityName?: string) {
    const qs = cityName ? `?cityName=${encodeURIComponent(cityName)}` : ''
    return request<DynamicAdvisoryItem[]>(`/api/v1/admin/advisories${qs}`)
  },

  createAdvisory(payload: Partial<DynamicAdvisoryItem>) {
    return request<DynamicAdvisoryItem>('/api/v1/admin/advisories', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  deleteAdvisory(id: number | string) {
    return request<void>(`/api/v1/admin/advisories/${id}`, {
      method: 'DELETE'
    })
  },

  listCities(province?: string, keyword?: string) {
    const params = new URLSearchParams()
    if (province) params.set('province', province)
    if (keyword) params.set('keyword', keyword)
    const qs = params.toString()
    return request<CityProfileItem[]>(`/api/v1/admin/cities${qs ? `?${qs}` : ''}`)
  },

  saveCity(payload: Partial<CityProfileItem>) {
    return request<CityProfileItem>('/api/v1/admin/cities', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  getCityAggregate(id: number | string) {
    return request<CityAggregateVO>(`/api/v1/admin/cities/${id}/aggregate`)
  },

  deleteCity(id: number | string) {
    return request<void>(`/api/v1/admin/cities/${id}`, {
      method: 'DELETE'
    })
  },

  listThemes() {
    return request<AdminThemeRow[]>('/api/v1/admin/themes')
  },

  saveTheme(payload: Partial<TripThemeItem> & { cityIds?: Array<number | string> }) {
    return request<TripThemeItem>('/api/v1/admin/themes', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  deleteTheme(id: number | string) {
    return request<void>(`/api/v1/admin/themes/${id}`, {
      method: 'DELETE'
    })
  },

  listAiModels() {
    return request<AiModelConfigItem[]>('/api/v1/admin/ai-models')
  },

  createAiModel(payload: {
    configName: string
    provider: string
    baseUrl: string
    apiKey: string
    modelName: string
    timeoutSeconds?: number
    temperature?: number
    activate?: boolean
    remark?: string
  }) {
    return request<AiModelConfigItem>('/api/v1/admin/ai-models', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  updateAiModel(
    id: string,
    payload: {
      configName: string
      provider: string
      baseUrl: string
      apiKey?: string
      modelName: string
      timeoutSeconds?: number
      temperature?: number
      activate?: boolean
      remark?: string
    }
  ) {
    return request<AiModelConfigItem>(`/api/v1/admin/ai-models/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload)
    })
  },

  activateAiModel(id: string) {
    return request<AiModelConfigItem>(`/api/v1/admin/ai-models/${id}/activate`, {
      method: 'POST'
    })
  },

  testAiModel(id: string) {
    return request<AiModelTestResult>(`/api/v1/admin/ai-models/${id}/test`, {
      method: 'POST'
    })
  },

  deleteAiModel(id: string) {
    return request<void>(`/api/v1/admin/ai-models/${id}`, {
      method: 'DELETE'
    })
  }
}
