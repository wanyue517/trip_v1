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
  poiType?: string
  baseScore?: number
  bestTimeSlot?: string
  isRouteAnchor?: boolean
  anchorName?: string
  status?: string
  imageUrl?: string
  externalId?: string
  bookingLeadDays?: number
  bookingDifficulty?: string
  bookingChannel?: string
  reservationRequired?: boolean
  crowdLevel?: string
  pitfallWarning?: string
  cityId?: string | number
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
  crowdLevel?: string
  popularScore: number
  recommendedDaysMin: number
  recommendedDaysMax: number
  intro?: string
  coverImageUrl?: string
  galleryImagesJson?: string | null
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
  galleryImagesJson?: string | null
  accentColor: string
  enabled: boolean
}

export interface AdminThemeRow {
  theme: TripThemeItem
  cityIds: Array<number | string>
}

export interface TagContextRule {
  when: Record<string, string[]>
  scoreDelta: number
  badge?: string
}

export interface AdminTagItem {
  id: string
  tagCode: string
  tagName: string
  category: string
  scope: 'CITY' | 'POI' | 'BOTH' | string
  polarity: 'POSITIVE' | 'NEUTRAL' | 'NEGATIVE_SOFT' | 'HARD_BLOCK' | string
  defaultScoreDelta: number
  decayHalfLifeDays?: number | null
  badgeColor: string
  isDynamic: boolean
  synonyms: string[]
  contextRules: TagContextRule[]
  enabled: boolean
}

export interface PoiClosedRule {
  weekdays?: number[]
  months?: number[]
  excludeHolidays?: boolean
}

export interface AdminPoiTagRel {
  tagId: string
  tagCode: string
  tagName: string
  polarity: string
  badgeColor: string
  baseWeight?: number | null
  effectiveWeight?: number | null
  validFrom?: string | null
  validUntil?: string | null
  lastRefreshedAt?: string | null
  source?: string
  lockedByAdmin: boolean
  note?: string | null
}

export interface AdminPoiItem {
  id: string
  cityId?: string | null
  cityCode?: string
  cityName: string
  externalId?: string | null
  category?: string
  poiType: string
  bestTimeSlot: string
  baseScore: number
  title: string
  summary?: string | null
  imageUrl?: string | null
  priceRange?: string | null
  transitConvenience?: string | null
  ticketInfo?: string | null
  openHoursStatus?: string | null
  durationMin?: number
  latitude?: number | null
  longitude?: number | null
  closedRules?: PoiClosedRule | null
  lockedFields: string[]
  recommended: boolean
  sortOrder?: number
  source?: string
  enabled: boolean
  trendTier?: 'NORMAL' | 'B' | 'A' | 'S' | string
  effectiveViralScore?: number
  updatedAt?: string | null
  isRouteAnchor?: boolean
  anchorName?: string | null
  status?: string | null
  reservationRequired?: boolean
  bookingLeadDays?: number | null
  bookingDifficulty?: string | null
  bookingChannel?: string | null
  crowdLevel?: string | null
  physicalIntensity?: number | null
  pitfallWarning?: string | null
  scenicLevel?: string | null
  altitudeM?: number | null
  address?: string | null
  contactPhone?: string | null
  ticketPriceMin?: number | null
  ticketPriceMax?: number | null
  freePolicy?: string | null
  openTimeRange?: string | null
  lastEntryTime?: string | null
  amapPoiId?: string | null
  externalRating?: number | null
  lastVerifiedAt?: string | null
  tags: AdminPoiTagRel[]
}

export interface PoiImportRowDiff {
  rowIndex: number
  action: 'INSERT' | 'UPDATE' | 'SKIP' | 'CONFLICT_SUSPECT' | 'FAILED' | string
  matchedPoiId?: string | null
  cityName?: string | null
  title?: string | null
  poiType?: string | null
  changes: string[]
  lockedSkips: string[]
  message: string
}

export interface PoiImportPreview {
  format: string
  fileName: string
  mergeMode: string
  totalRows: number
  insertCount: number
  updateCount: number
  skipCount: number
  conflictCount: number
  failedCount: number
  rows: PoiImportRowDiff[]
}

export interface PoiImportBatch {
  id: string
  batchNo: string
  format: string
  fileName: string
  mergeMode: string
  status: string
  totalRows: number
  insertedCount: number
  updatedCount: number
  skippedCount: number
  failedCount: number
  createdAt?: string | null
  rolledBackAt?: string | null
}

export interface AiTraceSpanItem {
  id: string
  seq: number
  spanType: 'LLM_CALL' | 'INTENT_CLASSIFY' | 'GUARDRAIL' | 'TOOL_CALL' | string
  spanName: string
  inputJson?: string | null
  outputJson?: string | null
  status: string
  latencyMs: number
  createdAt?: string | null
}

export interface AiTurnTraceItem {
  id: string
  conversationId: string
  conversationTitle?: string
  ownerId: string
  userInput?: string | null
  currentCity?: string | null
  modelName?: string | null
  intentMode?: string | null
  strategyName?: string | null
  parsedIntentJson?: string | null
  assistantReply?: string | null
  blocksSummary?: string | null
  status: string
  errorMessage?: string | null
  spanCount: number
  totalLatencyMs: number
  createdAt?: string | null
  spans: AiTraceSpanItem[]
}

const TOKEN_KEY = 'trip_admin_token'
const BASE_URL_KEY = 'trip_admin_base_url'
const DEFAULT_BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined) || 'http://127.0.0.1:8080'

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

export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  return request<T>(path, init)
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

async function requestForm<T>(path: string, formData: FormData): Promise<T> {
  const token = getAccessToken()
  const headers = new Headers()
  if (token) {
    headers.set('Authorization', `Bearer ${token}`)
  }

  const res = await fetch(`${getApiBaseUrl()}${path}`, {
    method: 'POST',
    headers,
    body: formData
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
  },

  listTags(params?: { scope?: string; polarity?: string; keyword?: string }) {
    const qs = new URLSearchParams()
    if (params?.scope) qs.set('scope', params.scope)
    if (params?.polarity) qs.set('polarity', params.polarity)
    if (params?.keyword) qs.set('keyword', params.keyword)
    const s = qs.toString()
    return request<AdminTagItem[]>(`/api/v1/admin/tags${s ? `?${s}` : ''}`)
  },

  createTag(payload: Partial<AdminTagItem>) {
    return request<AdminTagItem>('/api/v1/admin/tags', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  updateTag(id: string, payload: Partial<AdminTagItem>) {
    return request<AdminTagItem>(`/api/v1/admin/tags/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload)
    })
  },

  deleteTag(id: string) {
    return request<void>(`/api/v1/admin/tags/${id}`, { method: 'DELETE' })
  },

  listPois(params?: {
    cityId?: string
    poiType?: string
    tagCode?: string
    polarity?: string
    enabled?: string
    keyword?: string
  }) {
    const qs = new URLSearchParams()
    if (params?.cityId) qs.set('cityId', params.cityId)
    if (params?.poiType) qs.set('poiType', params.poiType)
    if (params?.tagCode) qs.set('tagCode', params.tagCode)
    if (params?.polarity) qs.set('polarity', params.polarity)
    if (params?.enabled) qs.set('enabled', params.enabled)
    if (params?.keyword) qs.set('keyword', params.keyword)
    const s = qs.toString()
    return request<AdminPoiItem[]>(`/api/v1/admin/pois${s ? `?${s}` : ''}`)
  },

  createPoi(payload: Record<string, unknown>) {
    return request<AdminPoiItem>('/api/v1/admin/pois', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  updatePoi(id: string, payload: Record<string, unknown>) {
    return request<AdminPoiItem>(`/api/v1/admin/pois/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload)
    })
  },

  batchUpdatePoiTags(payload: {
    poiIds: number[]
    addTagCodes?: string[]
    removeTagCodes?: string[]
    enabled?: boolean
    lockByAdmin?: boolean
    validFrom?: string
    validUntil?: string
    note?: string
  }) {
    return request<{ affected: number }>('/api/v1/admin/pois/batch-tags', {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  deletePoi(id: string) {
    return request<void>(`/api/v1/admin/pois/${id}`, { method: 'DELETE' })
  },

  setPoiTrendTier(id: string, payload: { trendTier: string; note?: string }) {
    return request<AdminPoiItem>(`/api/v1/admin/pois/${id}/trend-tier`, {
      method: 'POST',
      body: JSON.stringify(payload)
    })
  },

  previewPoiFile(file: File, mergeMode: 'PATCH' | 'SYNC') {
    const fd = new FormData()
    fd.append('file', file)
    fd.append('mergeMode', mergeMode)
    return requestForm<PoiImportPreview>('/api/v1/admin/pois/import/preview', fd)
  },

  previewPoiJson(rawJson: string, mergeMode: 'PATCH' | 'SYNC') {
    return request<PoiImportPreview>(`/api/v1/admin/pois/import/preview-json?mergeMode=${mergeMode}`, {
      method: 'POST',
      body: rawJson
    })
  },

  commitPoiFile(file: File, mergeMode: 'PATCH' | 'SYNC') {
    const fd = new FormData()
    fd.append('file', file)
    fd.append('mergeMode', mergeMode)
    return requestForm<PoiImportBatch>('/api/v1/admin/pois/import/commit', fd)
  },

  commitPoiJson(rawJson: string, mergeMode: 'PATCH' | 'SYNC') {
    return request<PoiImportBatch>(`/api/v1/admin/pois/import/commit-json?mergeMode=${mergeMode}`, {
      method: 'POST',
      body: rawJson
    })
  },

  listImportBatches() {
    return request<PoiImportBatch[]>('/api/v1/admin/pois/import/batches')
  },

  rollbackImportBatch(batchId: string) {
    return request<PoiImportBatch>(`/api/v1/admin/pois/import/batches/${batchId}/rollback`, {
      method: 'POST'
    })
  },

  async downloadPoiTemplate() {
    const token = getAccessToken()
    const headers = new Headers()
    if (token) headers.set('Authorization', `Bearer ${token}`)
    const res = await fetch(`${getApiBaseUrl()}/api/v1/admin/pois/import/template`, { headers })
    if (!res.ok) throw new Error('模板下载失败')
    const blob = await res.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = 'poi-import-template.xlsx'
    a.click()
    URL.revokeObjectURL(url)
  },

  listAiTraces(params?: { conversationId?: string; intentMode?: string; status?: string; keyword?: string; limit?: number }) {
    const qs = new URLSearchParams()
    if (params?.conversationId) qs.set('conversationId', params.conversationId)
    if (params?.intentMode) qs.set('intentMode', params.intentMode)
    if (params?.status) qs.set('status', params.status)
    if (params?.keyword) qs.set('keyword', params.keyword)
    if (params?.limit) qs.set('limit', String(params.limit))
    const s = qs.toString()
    return request<AiTurnTraceItem[]>(`/api/v1/admin/ai-traces${s ? `?${s}` : ''}`)
  },

  getAiTraceDetail(id: string) {
    return request<AiTurnTraceItem>(`/api/v1/admin/ai-traces/${id}`)
  },

  async uploadMediaFile(file: File): Promise<{ fileName: string; url: string }> {
    const token = getAccessToken()
    const headers = new Headers()
    if (token) headers.set('Authorization', `Bearer ${token}`)
    const formData = new FormData()
    formData.append('file', file)
    const res = await fetch(`${getApiBaseUrl()}/api/v1/media/upload-file`, {
      method: 'POST',
      headers,
      body: formData
    })
    const json = (await res.json()) as ApiResponse<{ fileName: string; url: string }>
    if (!res.ok || json.code !== 0) {
      throw new Error(json.message || '图片上传失败')
    }
    return json.data
  },

  resolveMediaUrl(url?: string | null): string {
    if (!url) return ''
    if (url.startsWith('http://') || url.startsWith('https://')) return url
    const base = getApiBaseUrl().replace(/\/+$/, '')
    return url.startsWith('/') ? `${base}${url}` : `${base}/${url}`
  },

  listRealtimeWeather(keyword?: string, province?: string) {
    const qs = new URLSearchParams()
    if (keyword) qs.set('keyword', keyword)
    if (province) qs.set('province', province)
    const s = qs.toString()
    return request<AdminCityRealtimeWeather[]>(`/api/v1/admin/weather/realtime${s ? `?${s}` : ''}`)
  },

  listWeatherHistory(params?: { cityName?: string; scope?: 'ALL' | 'FORECAST' | 'HISTORY'; limit?: number }) {
    const qs = new URLSearchParams()
    if (params?.cityName) qs.set('cityName', params.cityName)
    if (params?.scope) qs.set('scope', params.scope)
    if (params?.limit) qs.set('limit', String(params.limit))
    const s = qs.toString()
    return request<AdminWeatherDailyRecord[]>(`/api/v1/admin/weather/history${s ? `?${s}` : ''}`)
  },

  updateWeatherDaily(
    id: string,
    payload: {
      weatherText?: string
      tempMin?: number
      tempMax?: number
      precipitationMm?: number
      snowfallCm?: number
    }
  ) {
    return request<AdminWeatherDailyRecord>(`/api/v1/admin/weather/daily/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload)
    })
  },

  refreshAllWeather() {
    return request<{ updatedCities: number }>('/api/v1/admin/weather/refresh', {
      method: 'POST'
    })
  }
}

export interface AdminCityRealtimeWeather {
  cityId: string
  cityName: string
  province: string
  region?: string | null
  dailyId?: string | null
  forecastDate?: string | null
  weatherCode?: number | null
  weatherText: string
  currentTemp?: number | null
  tempMin?: number | null
  tempMax?: number | null
  precipitationMm?: number | null
  snowfallCm?: number | null
  isSnowing: boolean
  isRainy: boolean
  isWarm: boolean
  source: string
  updatedAt?: string | null
}

export interface AdminWeatherDailyRecord {
  id: string
  cityId?: string | null
  cityName: string
  province: string
  forecastDate: string
  isHistory: boolean
  weatherCode?: number | null
  weatherText: string
  tempMin?: number | null
  tempMax?: number | null
  precipitationMm?: number | null
  snowfallCm?: number | null
  source?: string | null
  updatedAt?: string | null
}

export interface ScheduledJobItem {
  id: number | string
  jobCode: string
  jobName: string
  jobGroup: string
  description?: string
  cronExpr: string
  intervalLabel?: string
  enabled: boolean
  notifyEmailEnabled: boolean
  notifyEmailTo?: string | null
  lastRunAt?: string | null
  lastStatus?: string | null
  lastSummary?: string | null
  nextRunAt?: string | null
}

export interface JobExecutionLogItem {
  id: number | string
  jobId: number | string
  jobCode: string
  triggerType: string
  status: string
  fetchedCount: number
  proposalsCreated: number
  proposalsMerged: number
  durationMs: number
  summary?: string
  errorMessage?: string | null
  startedAt: string
  finishedAt?: string | null
}

export interface ChangeProposalItem {
  id: number | string
  dedupKey: string
  batchDate: string
  lastSeenDate: string
  hitCount: number
  priority: 'P0_URGENT' | 'P1_HIGH' | 'P2_NORMAL' | string
  moduleType: string
  actionType: string
  targetEntityId?: number | string | null
  cityName?: string | null
  title: string
  diffSummary?: string | null
  beforeJson?: string | null
  afterJson: string
  evidenceJson?: string | null
  confidence: number
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | string
  reviewedBy?: string | null
  reviewedAt?: string | null
  reviewNote?: string | null
}

export interface ProposalListResponse {
  items: ChangeProposalItem[]
  todayDate: string
  stats: {
    totalPending: number
    todayPending: number
    carryoverPending: number
    p0Urgent: number
    p1High: number
  }
}

export interface EntityChangeLogItem {
  id: number | string
  entityType: string
  entityId: number | string
  cityName?: string | null
  entityTitle: string
  changeType: string
  diffSummary?: string | null
  beforeJson?: string | null
  afterJson?: string | null
  sourceUrl?: string | null
  proposalId?: number | string | null
  operator: string
  createdAt: string
}

export interface ClassicRouteItem {
  id: number | string
  routeCode: string
  title: string
  originCity: string
  regionTag: string
  transportMode: string
  minDays: number
  maxDays: number
  roundTrip: boolean
  nodesJson: string
  summary?: string | null
  popularity: number
  enabled: boolean
}

export interface ScenicAnchorItem {
  poiId: number | string
  cityId?: number | string
  cityName: string
  anchorName: string
  title: string
  latitude?: number | null
  longitude?: number | null
  baseScore?: number | null
}

export const automationApi = {
  listJobs() {
    return request<ScheduledJobItem[]>('/api/v1/admin/automation/jobs')
  },
  updateJob(id: number | string, payload: Partial<ScheduledJobItem>) {
    return request<ScheduledJobItem>(`/api/v1/admin/automation/jobs/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload)
    })
  },
  runJobNow(id: number | string) {
    return request<JobExecutionLogItem>(`/api/v1/admin/automation/jobs/${id}/run`, {
      method: 'POST'
    })
  },
  listJobLogs(jobCode?: string, limit = 40) {
    const qs = new URLSearchParams({ limit: String(limit) })
    if (jobCode) qs.set('jobCode', jobCode)
    return request<JobExecutionLogItem[]>(`/api/v1/admin/automation/jobs/logs?${qs.toString()}`)
  },
  listProposals(params: { status?: string; priority?: string; batchScope?: string; moduleType?: string }) {
    const qs = new URLSearchParams()
    if (params.status) qs.set('status', params.status)
    if (params.priority) qs.set('priority', params.priority)
    if (params.batchScope) qs.set('batchScope', params.batchScope)
    if (params.moduleType) qs.set('moduleType', params.moduleType)
    return request<ProposalListResponse>(`/api/v1/admin/automation/proposals?${qs.toString()}`)
  },
  approveProposal(id: number | string, payload?: { afterJson?: string; reviewNote?: string }) {
    return request<ChangeProposalItem>(`/api/v1/admin/automation/proposals/${id}/approve`, {
      method: 'POST',
      body: JSON.stringify(payload || {})
    })
  },
  rejectProposal(id: number | string, reviewNote?: string) {
    return request<ChangeProposalItem>(`/api/v1/admin/automation/proposals/${id}/reject`, {
      method: 'POST',
      body: JSON.stringify({ reviewNote: reviewNote || '' })
    })
  },
  batchApproveProposals(ids: Array<number | string>, reviewNote?: string) {
    return request<{ total: number; succeeded: number; failed: number }>('/api/v1/admin/automation/proposals/batch-approve', {
      method: 'POST',
      body: JSON.stringify({ ids, reviewNote: reviewNote || '' })
    })
  },
  batchRejectProposals(ids: Array<number | string>, reviewNote?: string) {
    return request<{ total: number; succeeded: number; failed: number }>('/api/v1/admin/automation/proposals/batch-reject', {
      method: 'POST',
      body: JSON.stringify({ ids, reviewNote: reviewNote || '' })
    })
  },
  listChangeLogs(params?: { entityType?: string; cityName?: string; limit?: number }) {
    const qs = new URLSearchParams()
    if (params?.entityType && params.entityType !== 'ALL') qs.set('entityType', params.entityType)
    if (params?.cityName) qs.set('cityName', params.cityName)
    if (params?.limit) qs.set('limit', String(params.limit))
    return request<EntityChangeLogItem[]>(`/api/v1/admin/automation/change-logs?${qs.toString()}`)
  },
  rollbackChangeLog(id: number | string) {
    return request<EntityChangeLogItem>(`/api/v1/admin/automation/change-logs/${id}/rollback`, {
      method: 'POST',
      body: JSON.stringify({})
    })
  },
  listClassicRoutes() {
    return request<ClassicRouteItem[]>('/api/v1/admin/classic-routes')
  },
  listScenicAnchors() {
    return request<ScenicAnchorItem[]>('/api/v1/admin/classic-routes/anchors')
  }
}
