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

const FALLBACK_DICTS: Record<string, Record<string, { label: string; variant?: string }>> = {
  PROPOSAL_PRIORITY: {
    P0_URGENT: { label: '紧急预警', variant: 'destructive' },
    P1_HIGH: { label: '高优先级', variant: 'default' },
    P2_NORMAL: { label: '常规更新', variant: 'secondary' }
  },
  REVIEW_STATUS: {
    PENDING: { label: '待审核', variant: 'secondary' },
    APPROVED: { label: '已通过', variant: 'default' },
    REJECTED: { label: '已驳回', variant: 'destructive' },
    RESOLVED: { label: '已处理', variant: 'default' },
    IGNORED: { label: '已忽略', variant: 'outline' }
  },
  MODULE_TYPE: {
    POI: { label: '景点信息', variant: 'outline' },
    ADVISORY: { label: '闭园与预警', variant: 'destructive' },
    BOOKING_RULE: { label: '预约规则', variant: 'secondary' },
    CLASSIC_ROUTE: { label: '经典环线', variant: 'outline' }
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
    INTERCITY: { label: '城际轨交', variant: 'secondary' },
    TRAIN: { label: '普速火车', variant: 'secondary' },
    FLIGHT: { label: '飞机', variant: 'default' },
    CHARTER: { label: '包车拼车', variant: 'secondary' },
    BUS: { label: '城际大巴', variant: 'outline' },
    FERRY: { label: '轮渡游船', variant: 'outline' }
  },
  NODE_TYPE: {
    CITY: { label: '枢纽城市', variant: 'secondary' },
    SCENIC_ANCHOR: { label: '景区锚点', variant: 'default' }
  },
  BOOKING_DIFFICULTY: {
    EASY: { label: '随买随进', variant: 'outline' },
    MODERATE: { label: '建议预约', variant: 'secondary' },
    HARD: { label: '热门难约', variant: 'default' },
    EXTREME: { label: '极难抢票', variant: 'destructive' }
  }
}

const dictState = reactive<{
  loaded: boolean
  map: Record<string, Record<string, { label: string; variant?: string }>>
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

export function dictLabel(dictType: string, code?: string | null, fallback = '未知'): string {
  if (!code) return fallback
  const hit = dictState.map[dictType]?.[code] ?? dictState.map[dictType]?.[code.toUpperCase()]
  return hit?.label ?? fallback
}

export function dictVariant(dictType: string, code?: string | null): 'default' | 'secondary' | 'destructive' | 'outline' {
  if (!code) return 'outline'
  const hit = dictState.map[dictType]?.[code] ?? dictState.map[dictType]?.[code.toUpperCase()]
  const v = hit?.variant
  if (v === 'default' || v === 'secondary' || v === 'destructive' || v === 'outline') {
    return v
  }
  return 'outline'
}
