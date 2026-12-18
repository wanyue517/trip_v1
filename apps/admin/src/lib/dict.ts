import { reactive } from 'vue'
import { getApiBaseUrl, getAccessToken } from '@/lib/api'

export interface SysDictEntry {
  id?: number | string
  dictType: string
  itemCode: string
  itemLabel: string
  badgeVariant?: string | null
  sortOrder?: number
}

export interface DictMeta {
  label: string
  variant?: 'default' | 'secondary' | 'destructive' | 'outline' | string
}

const FALLBACK_DICTS: Record<string, Record<string, DictMeta>> = {
  STORAGE_PROVIDER: {
    LOCAL_DISK: { label: '服务器本地磁盘', variant: 'secondary' },
    S3_COMPATIBLE: { label: 'S3 兼容对象存储', variant: 'default' }
  },
  SOCIAL_VISIBILITY: {
    PUBLIC: { label: '公开可见', variant: 'default' },
    TRIP_MEMBERS: { label: '仅同行人', variant: 'secondary' },
    PRIVATE: { label: '仅自己', variant: 'outline' }
  },
  SOCIAL_STATUS: {
    PUBLISHED: { label: '已公开', variant: 'default' },
    AUDITING: { label: '待审核(熔断)', variant: 'destructive' },
    HIDDEN: { label: '已隐藏', variant: 'secondary' },
    DELETED: { label: '已删除', variant: 'outline' }
  },
  REPORT_REASON: {
    SPAM_AD: { label: '广告引流', variant: 'secondary' },
    INAPPROPRIATE: { label: '违规低俗', variant: 'destructive' },
    FAKE_INFO: { label: '虚假误导', variant: 'default' },
    HARASSMENT: { label: '恶意攻击', variant: 'destructive' },
    OTHER: { label: '其他', variant: 'outline' }
  },
  ACTION_TYPE: {
    CREATE: { label: '新增', variant: 'default' },
    UPDATE: { label: '变更', variant: 'secondary' },
    CLOSE_ALERT: { label: '闭园预警', variant: 'destructive' }
  },
  PROPOSAL_PRIORITY: {
    P0_URGENT: { label: '紧急预警', variant: 'destructive' },
    P1_HIGH: { label: '高优先级', variant: 'default' },
    P2_NORMAL: { label: '常规更新', variant: 'secondary' }
  },
  REVIEW_STATUS: {
    PENDING: { label: '待审核', variant: 'secondary' },
    OPEN: { label: '待处理', variant: 'secondary' },
    APPROVED: { label: '已通过', variant: 'default' },
    REJECTED: { label: '已驳回', variant: 'destructive' },
    RESOLVED: { label: '已处理', variant: 'default' },
    IGNORED: { label: '已忽略', variant: 'outline' },
    CLOSED: { label: '已关闭', variant: 'outline' }
  },
  MODULE_TYPE: {
    POI: { label: '景点信息', variant: 'outline' },
    CITY: { label: '城市档案', variant: 'outline' },
    HUB: { label: '交通枢纽', variant: 'outline' },
    ADVISORY: { label: '闭园与预警', variant: 'destructive' },
    BOOKING_RULE: { label: '预约规则', variant: 'secondary' },
    CLASSIC_ROUTE: { label: '经典环线', variant: 'outline' },
    COST_PROFILE: { label: '预算画像', variant: 'outline' }
  },
  CHANGE_TYPE: {
    CREATED: { label: '首次新增', variant: 'default' },
    VIRAL_SURGE: { label: '爆火上榜', variant: 'default' },
    CLOSED: { label: '临时闭园', variant: 'destructive' },
    REOPENED: { label: '恢复开放', variant: 'default' },
    BOOKING_RULE: { label: '预约规则变动', variant: 'secondary' },
    PRICE_CHANGE: { label: '票价变动', variant: 'secondary' },
    UPDATED: { label: '信息更新', variant: 'outline' },
    ROLLBACK: { label: '历史回滚', variant: 'secondary' }
  },
  JOB_GROUP: {
    POI_DISCOVERY: { label: '景点巡检', variant: 'outline' },
    BOOKING: { label: '预约规则', variant: 'outline' },
    WEATHER: { label: '天气同步', variant: 'outline' },
    FARE: { label: '票价缓存', variant: 'outline' },
    ADVISORY: { label: '汇总通知', variant: 'outline' }
  },
  JOB_STATUS: {
    IDLE: { label: '待运行', variant: 'secondary' },
    RUNNING: { label: '运行中', variant: 'default' },
    SUCCESS: { label: '执行成功', variant: 'secondary' },
    FAILED: { label: '执行失败', variant: 'destructive' }
  },
  TRIGGER_TYPE: {
    SCHEDULED: { label: '定时触发', variant: 'outline' },
    MANUAL: { label: '手动触发', variant: 'secondary' }
  },
  TRANSPORT_MODE: {
    DRIVE: { label: '自驾', variant: 'default' },
    HSR: { label: '高铁动车', variant: 'default' },
    RAIL: { label: '铁路', variant: 'default' },
    INTERCITY: { label: '城际轨交', variant: 'secondary' },
    TRAIN: { label: '普速火车', variant: 'secondary' },
    FLIGHT: { label: '飞机', variant: 'default' },
    CHARTER: { label: '包车拼车', variant: 'secondary' },
    BUS: { label: '城际大巴', variant: 'outline' },
    FERRY: { label: '轮渡游船', variant: 'outline' }
  },
  HUB_TYPE: {
    HSR: { label: '高铁站', variant: 'default' },
    TRAIN: { label: '火车站', variant: 'secondary' },
    AIRPORT: { label: '机场', variant: 'default' },
    BUS: { label: '客运站', variant: 'outline' },
    PORT: { label: '港口码头', variant: 'outline' },
    METRO: { label: '跨城地铁', variant: 'secondary' }
  },
  HUB_TIER: {
    CORE: { label: '核心枢纽', variant: 'default' },
    MAIN: { label: '主枢纽', variant: 'secondary' },
    SECONDARY: { label: '辅助枢纽', variant: 'outline' },
    REGIONAL: { label: '区域站点', variant: 'outline' },
    SUBURB: { label: '远郊站点', variant: 'outline' }
  },
  SCENIC_LEVEL: {
    '5A': { label: '国家 5A 景区', variant: 'default' },
    '4A': { label: '国家 4A 景区', variant: 'secondary' },
    '3A': { label: '国家 3A 景区', variant: 'outline' },
    WORLD_HERITAGE: { label: '世界遗产', variant: 'default' },
    NATIONAL_RELIC: { label: '全国重点文保', variant: 'secondary' },
    NONE: { label: '未评级', variant: 'outline' }
  },
  GUIDE_CATEGORY: {
    SPOT: { label: '景点', variant: 'default' },
    FOOD: { label: '美食', variant: 'secondary' },
    REST: { label: '休闲歇脚', variant: 'outline' },
    HOTEL_ZONE: { label: '住宿片区', variant: 'outline' },
    SHOPPING: { label: '购物', variant: 'outline' }
  },
  POI_TYPE: {
    SCENIC: { label: '自然风光', variant: 'secondary' },
    CULTURE: { label: '人文古迹', variant: 'secondary' },
    LANDMARK: { label: '城市地标', variant: 'default' },
    PARK: { label: '公园乐园', variant: 'secondary' },
    DISTRICT: { label: '街区古镇', variant: 'secondary' },
    FOOD_LANDMARK: { label: '美食地标', variant: 'outline' },
    EXPERIENCE: { label: '体验演艺', variant: 'outline' },
    NIGHTLIFE: { label: '夜游夜景', variant: 'outline' },
    MUSEUM: { label: '博物馆', variant: 'secondary' },
    SHOPPING: { label: '商圈市集', variant: 'outline' }
  },
  POI_STATUS: {
    ACTIVE: { label: '正常开放', variant: 'default' },
    INACTIVE: { label: '已停用', variant: 'secondary' },
    CLOSED: { label: '已关闭/闭园', variant: 'destructive' },
    TEMP_CLOSED: { label: '临时闭园', variant: 'destructive' },
    DRAFT: { label: '草稿', variant: 'outline' },
    PENDING: { label: '待审核', variant: 'secondary' },
    ARCHIVED: { label: '已归档', variant: 'outline' }
  },
  NODE_TYPE: {
    CITY: { label: '枢纽城市', variant: 'secondary' },
    SCENIC_ANCHOR: { label: '景区锚点', variant: 'default' }
  },
  CITY_TIER: {
    TIER1: { label: '一线城市', variant: 'default' },
    NEW_TIER1: { label: '新一线', variant: 'default' },
    TIER2: { label: '二线/重点', variant: 'secondary' },
    TIER3: { label: '三线城市', variant: 'outline' },
    TIER4: { label: '四线城市', variant: 'outline' },
    TIER5: { label: '五线/县域', variant: 'outline' }
  },
  CROWD_LEVEL: {
    LOW: { label: '舒适人少', variant: 'outline' },
    MEDIUM: { label: '适中', variant: 'secondary' },
    HIGH: { label: '较拥挤', variant: 'default' },
    VERY_HIGH: { label: '极度热门', variant: 'destructive' }
  },
  TIME_SLOT: {
    MORNING: { label: '上午', variant: 'outline' },
    NOON: { label: '中午', variant: 'outline' },
    LUNCH: { label: '午餐', variant: 'outline' },
    AFTERNOON: { label: '下午', variant: 'outline' },
    EVENING: { label: '傍晚', variant: 'outline' },
    DINNER: { label: '晚餐', variant: 'outline' },
    NIGHT: { label: '夜间', variant: 'secondary' },
    ANY: { label: '全天皆宜', variant: 'outline' },
    FULL_DAY: { label: '建议全天', variant: 'secondary' }
  },
  BOOKING_DIFFICULTY: {
    EASY: { label: '随买随进', variant: 'outline' },
    MODERATE: { label: '建议预约', variant: 'secondary' },
    HARD: { label: '热门难约', variant: 'default' },
    EXTREME: { label: '极难抢票', variant: 'destructive' }
  },
  DATA_SOURCE: {
    ADMIN_IMPORT: { label: '后台导入', variant: 'secondary' },
    ADMIN: { label: '后台维护', variant: 'secondary' },
    MANUAL: { label: '人工录入', variant: 'secondary' },
    SEED: { label: '基础精选', variant: 'secondary' },
    CURATED: { label: '人工精选', variant: 'default' },
    OSM_T1: { label: 'OSM 增量', variant: 'outline' },
    OSM: { label: 'OSM 开源', variant: 'outline' },
    AMAP: { label: '高德地图', variant: 'outline' },
    AMAP_DISCOVERY: { label: '高德自动发现', variant: 'default' },
    OPEN_METEO: { label: 'Open-Meteo', variant: 'outline' },
    API: { label: '外部接口', variant: 'outline' },
    DB: { label: '本地库', variant: 'outline' },
    MOCK: { label: '模拟兜底', variant: 'outline' },
    USER: { label: '用户上报', variant: 'secondary' },
    AI: { label: 'AI 生成', variant: 'secondary' },
    LLM: { label: 'AI 识别', variant: 'secondary' },
    IMPORT_BATCH: { label: '批量导入', variant: 'secondary' }
  },
  ADVISORY_TYPE: {
    RENOVATION: { label: '改造封控', variant: 'destructive' },
    CLOSED_TEMP: { label: '临时闭园', variant: 'destructive' },
    WEATHER_ALERT: { label: '天气预警', variant: 'destructive' },
    CROWD_SURGE: { label: '客流拥堵', variant: 'default' },
    CLOSED: { label: '闭园/暂停开放', variant: 'destructive' },
    MAINTENANCE: { label: '维修维护', variant: 'destructive' },
    WEATHER: { label: '恶劣天气', variant: 'destructive' },
    CROWD: { label: '客流拥挤', variant: 'default' },
    TRAFFIC: { label: '交通管制', variant: 'default' },
    SAFETY: { label: '安全提示', variant: 'destructive' },
    EVENT: { label: '节庆活动', variant: 'secondary' },
    TICKET: { label: '票务/预约变动', variant: 'secondary' },
    PRICE: { label: '价格变动', variant: 'secondary' },
    AVOID: { label: '避坑预警', variant: 'destructive' },
    GENERAL: { label: '综合提示', variant: 'outline' }
  },
  SEVERITY: {
    LOW: { label: '一般', variant: 'outline' },
    MEDIUM: { label: '中等', variant: 'secondary' },
    HIGH: { label: '严重', variant: 'destructive' },
    CRITICAL: { label: '紧急', variant: 'destructive' }
  },
  FEEDBACK_TYPE: {
    CLOSED: { label: '已闭园/停业', variant: 'destructive' },
    HOURS_WRONG: { label: '闭馆/时间有误', variant: 'secondary' },
    PITFALL: { label: '踩坑提醒', variant: 'secondary' },
    LOCATION_WRONG: { label: '地址/定位有误', variant: 'secondary' },
    WRONG_INFO: { label: '信息有误', variant: 'secondary' },
    WRONG_LOCATION: { label: '定位偏差', variant: 'secondary' },
    PRICE_CHANGE: { label: '票价变化', variant: 'outline' },
    HOURS_CHANGE: { label: '营业时间变化', variant: 'outline' },
    GREAT: { label: '体验好评', variant: 'default' },
    OTHER: { label: '其他建议', variant: 'outline' }
  },
  AI_PROVIDER: {
    OPENAI: { label: 'OpenAI', variant: 'secondary' },
    OPENAI_COMPATIBLE: { label: 'OpenAI 兼容', variant: 'secondary' },
    DEEPSEEK: { label: 'DeepSeek', variant: 'default' },
    QWEN: { label: '通义千问', variant: 'default' },
    DASHSCOPE: { label: '阿里云百炼', variant: 'default' },
    GEMINI: { label: 'Google Gemini', variant: 'secondary' },
    ANTHROPIC: { label: 'Anthropic', variant: 'secondary' },
    ZHIPU: { label: '智谱清言', variant: 'secondary' },
    MOONSHOT: { label: '月之暗面 Kimi', variant: 'secondary' },
    DOUBAO: { label: '字节豆包', variant: 'secondary' },
    OLLAMA: { label: '本地 Ollama', variant: 'outline' },
    MOCK: { label: '本地模拟', variant: 'outline' }
  },
  TRACE_STATUS: {
    SUCCESS: { label: '成功', variant: 'default' },
    OK: { label: '成功', variant: 'default' },
    FAILED: { label: '失败', variant: 'destructive' },
    ERROR: { label: '异常', variant: 'destructive' },
    RUNNING: { label: '执行中', variant: 'secondary' },
    PENDING: { label: '等待中', variant: 'secondary' },
    TIMEOUT: { label: '超时', variant: 'destructive' },
    SKIPPED: { label: '已跳过', variant: 'outline' },
    FALLBACK: { label: '已降级', variant: 'secondary' }
  },
  ERROR_SOURCE: {
    BACKEND: { label: '后端服务', variant: 'destructive' },
    IOS_APP: { label: 'iOS 客户端', variant: 'secondary' },
    ADMIN_WEB: { label: '后台管理', variant: 'outline' }
  },
  ERROR_MODULE: {
    ROUTE_PLAN: { label: '路线规划引擎', variant: 'destructive' },
    SSE_STREAM: { label: '流式对话通道', variant: 'secondary' },
    AI_CHAT: { label: 'AI 对话', variant: 'secondary' },
    CLIENT_DECODE: { label: '客户端解码/网络', variant: 'default' },
    FARE_API: { label: '实时票价接口', variant: 'outline' },
    SYSTEM: { label: '系统通用', variant: 'outline' }
  },
  ERROR_STATUS: {
    OPEN: { label: '待处理', variant: 'destructive' },
    RESOLVED: { label: '已排查', variant: 'default' },
    IGNORED: { label: '已忽略', variant: 'outline' }
  },
  INTENT_MODE: {
    DISCOVER_DESTINATION: { label: '目的地发现', variant: 'secondary' },
    PLAN_OR_REFINE: { label: '路线规划', variant: 'default' },
    INSIST_PLAN: { label: '坚持规划', variant: 'default' },
    TRAVEL_QA: { label: '旅行问答', variant: 'secondary' },
    CASUAL_CHAT: { label: '闲聊对话', variant: 'outline' },
    UNSUPPORTED: { label: '暂不支持', variant: 'outline' },
    PLAN: { label: '路线规划', variant: 'default' },
    RECOMMEND: { label: '灵感推荐', variant: 'secondary' },
    GUIDE: { label: '景点攻略', variant: 'secondary' },
    WEATHER: { label: '天气查询', variant: 'outline' },
    BUDGET: { label: '预算问答', variant: 'outline' },
    CHAT: { label: '自由问答', variant: 'outline' },
    CLARIFY: { label: '澄清追问', variant: 'outline' },
    MODIFY: { label: '修改行程', variant: 'secondary' },
    UNKNOWN: { label: '未分类', variant: 'outline' }
  },
  BATCH_STATUS: {
    PENDING: { label: '待预览', variant: 'secondary' },
    PREVIEWED: { label: '已预览', variant: 'secondary' },
    COMMITTED: { label: '已提交', variant: 'default' },
    FAILED: { label: '失败', variant: 'destructive' },
    PARTIAL: { label: '部分成功', variant: 'secondary' },
    ROLLED_BACK: { label: '已回滚', variant: 'outline' }
  },
  IMPORT_ACTION: {
    INSERT: { label: '新增', variant: 'default' },
    UPDATE: { label: '更新', variant: 'secondary' },
    SKIP: { label: '跳过', variant: 'outline' },
    CONFLICT_SUSPECT: { label: '疑似冲突', variant: 'destructive' },
    FAILED: { label: '失败', variant: 'destructive' }
  },
  TAG_SCOPE: {
    CITY: { label: '仅城市', variant: 'secondary' },
    POI: { label: '仅景点', variant: 'outline' },
    BOTH: { label: '城市与景点', variant: 'default' },
    ROUTE: { label: '路线', variant: 'outline' }
  },
  TAG_POLARITY: {
    POSITIVE: { label: '正向加分', variant: 'default' },
    NEUTRAL: { label: '中性特征', variant: 'secondary' },
    NEGATIVE_SOFT: { label: '软性扣分', variant: 'outline' },
    NEGATIVE: { label: '负向扣分', variant: 'outline' },
    HARD_BLOCK: { label: '硬性屏蔽', variant: 'destructive' }
  },
  TAG_CATEGORY: {
    LEVEL: { label: '景区等级', variant: 'default' },
    SPACE: { label: '空间环境', variant: 'outline' },
    TIME: { label: '时间时段', variant: 'outline' },
    BLOCK: { label: '闭馆拦截', variant: 'destructive' },
    SEASON: { label: '季节时令', variant: 'outline' },
    WEATHER: { label: '天气适配', variant: 'outline' },
    CROWD: { label: '客群偏好', variant: 'outline' },
    STYLE: { label: '玩法风格', variant: 'outline' },
    THEME: { label: '主题标签', variant: 'outline' },
    RISK: { label: '风险预警', variant: 'destructive' },
    SCENERY: { label: '景观类型', variant: 'outline' },
    CULTURE: { label: '人文历史', variant: 'outline' },
    FOOD: { label: '美食风味', variant: 'outline' },
    TRANSPORT: { label: '交通属性', variant: 'outline' },
    BUDGET: { label: '消费档位', variant: 'outline' },
    TREND: { label: '热度趋势', variant: 'secondary' },
    GENERAL: { label: '通用', variant: 'outline' }
  },
  SKILL_CATEGORY: {
    PLANNING: { label: '路线规划', variant: 'default' },
    RECOMMENDATION: { label: '目的地推荐', variant: 'secondary' },
    RECOMMEND: { label: '目的地推荐', variant: 'secondary' },
    KNOWLEDGE: { label: '知识问答', variant: 'secondary' },
    GUIDE: { label: '城市攻略', variant: 'secondary' },
    WEATHER: { label: '天气服务', variant: 'outline' },
    TRANSPORT: { label: '交通票价', variant: 'outline' },
    BUDGET: { label: '预算估算', variant: 'outline' },
    UTILITY: { label: '辅助工具', variant: 'outline' },
    CHAT: { label: '对话引导', variant: 'outline' }
  },
  TREND_TIER: {
    S: { label: 'S 级爆火', variant: 'destructive' },
    A: { label: 'A 级热门', variant: 'default' },
    B: { label: 'B 级上升', variant: 'secondary' },
    NORMAL: { label: '常规', variant: 'outline' }
  }
}

const dictState = reactive<{
  loaded: boolean
  map: Record<string, Record<string, DictMeta>>
}>({
  loaded: false,
  map: JSON.parse(JSON.stringify(FALLBACK_DICTS))
})

export async function loadSystemDicts(force = false) {
  if (dictState.loaded && !force) return
  const token = getAccessToken()
  if (!token) return
  try {
    const res = await fetch(`${getApiBaseUrl()}/api/v1/admin/dicts`, {
      headers: { Authorization: `Bearer ${token}` }
    })
    if (!res.ok) return
    const json = await res.json()
    if (json.code === 0 && json.data) {
      const grouped = json.data as Record<string, SysDictEntry[]>
      for (const [type, list] of Object.entries(grouped)) {
        if (!dictState.map[type]) dictState.map[type] = {}
        for (const item of list) {
          dictState.map[type][item.itemCode] = {
            label: item.itemLabel,
            variant: item.badgeVariant || undefined
          }
        }
      }
      dictState.loaded = true
    }
  } catch {
    // Keep built-in Chinese fallbacks
  }
}

export function dictLabel(dictType: string, code?: string | null, fallback?: string): string {
  if (!code) return fallback ?? '未知'
  const raw = String(code).trim()
  const upper = raw.toUpperCase()
  const hit = dictState.map[dictType]?.[raw] ?? dictState.map[dictType]?.[upper]
  if (hit?.label) return hit.label
  if (dictType === 'DATA_SOURCE') {
    const m = /^BATCH_(\d+)$/i.exec(upper)
    if (m) return `精选批次 ${m[1]}`
    if (upper.startsWith('OSM')) return 'OSM 增量'
    if (upper.startsWith('WEATHER') || upper.includes('METEO')) return '气象接口'
    if (upper.startsWith('AMAP') || upper.includes('GAODE')) return '高德地图'
  }
  if (fallback !== undefined) return fallback
  // Avoid leaking raw screaming-snake-case if caller passed no explicit fallback
  if (/^[A-Z0-9_]+$/.test(raw)) return '其他'
  return raw
}

export function dictVariant(
  dictType: string,
  code?: string | null
): 'default' | 'secondary' | 'destructive' | 'outline' {
  if (!code) return 'outline'
  const raw = String(code).trim()
  const upper = raw.toUpperCase()
  const hit = dictState.map[dictType]?.[raw] ?? dictState.map[dictType]?.[upper]
  const v = hit?.variant
  if (v === 'default' || v === 'secondary' || v === 'destructive' || v === 'outline') {
    return v
  }
  return 'outline'
}

export function dictOptions(dictType: string, includeAllLabel?: string): { value: string; label: string }[] {
  const entries = dictState.map[dictType] || {}
  const list = Object.entries(entries).map(([value, meta]) => ({ value, label: meta.label }))
  return includeAllLabel ? [{ value: '', label: includeAllLabel }, ...list] : list
}
