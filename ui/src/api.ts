import { axiosInstance } from '@halo-dev/api-client'

const BASE = '/apis/console.api.blog-analysis.halo.run/v1alpha1'

// Halo 的 API 會省略值為 null 的欄位，所以這些欄位都標為選填
export interface Metric {
  value: number
  previous?: number
}
export interface Count {
  name: string
  count: number
}
export interface Group {
  name: string
  posts: number
  views: number
  totalVisits: number
  dailyVisits: number
}
export interface TierPost {
  name: string
  title: string
  permalink: string
  views: number
}
export interface Tier {
  name: string
  description: string
  posts: number
  views: number
  share: number
  items: TierPost[]
}
export interface PostStat {
  name: string
  title: string
  permalink: string
  publishTime?: string
  categories: string[]
  views: number
  visitors: number
  finishRate?: number
  averageSeconds: number
  comments: number
  upvotes: number
  totalVisits: number
}
export interface Report {
  days: number
  from: string
  to: string
  trackingSince?: string
  trackedDays: number
  overview: {
    views: Metric
    visitors: Metric
    sessions: Metric
    comments: Metric
    upvotes: Metric
    viewsPerSession: Metric
    finishRate: Metric
    averageSeconds: Metric
    newVisitors: number
    returningVisitors: number
    totalVisits: number
    totalPosts: number
    scheduledPosts: number
  }
  trend: { date: string; views: number; visitors: number; cumulativeViews: number }[]
  months: { month: string; posts: number; cumulativePosts: number }[]
  funnel: { name: string; description: string; count: number }[]
  pyramid: { metric: string; tiers: Tier[]; tooNew: number }
  posts: PostStat[]
  categories: Group[]
  tags: Group[]
  sources: Count[]
  devices: Count[]
  browsers: Count[]
  systems: Count[]
  countries: Count[]
  hours: number[][]
}
export interface Advice {
  type: string
  priority: 'HIGH' | 'MEDIUM' | 'LOW'
  title: string
  evidence: string
  action: string
  posts: { name: string; title: string; permalink: string; note: string }[]
}
export interface Advices {
  items: Advice[]
  pending: string[]
  linkedPlugins: string[]
}
export interface DraftResult {
  score: number
  words: number
  minutes: number
  checks: { item: string; status: 'GOOD' | 'WARN'; message: string }[]
}
export interface Visitor {
  visitor: string
  ip?: string
  country?: string
  device: string
  browser: string
  os: string
  source: string
  views: number
  sessions: number
  firstSeen: number
  lastSeen: number
  lastPath: string
}
export interface Exclusions {
  visitors: string[]
  ips: string[]
  currentIp?: string
}
export interface Tool {
  plugin: string
  name: string
  protocolName: string
  title: string
  description: string
  readOnly: boolean
  inputSchema: Record<string, unknown>
}

async function get<T>(path: string, params?: object): Promise<T> {
  return (await axiosInstance.get<T>(BASE + path, { params })).data
}
async function post<T>(path: string, body: object): Promise<T> {
  return (await axiosInstance.post<T>(BASE + path, body)).data
}

export const api = {
  report: (days: number) => get<Report>('/report', { days }),
  suggestions: () => get<Advices>('/suggestions'),
  check: (draft: object) => post<DraftResult>('/drafts', draft),
  visitors: (page: number, keyword: string) =>
    get<{ items: Visitor[]; total: number; size: number }>('/visitors', { page, keyword }),
  exclusions: () => get<Exclusions>('/exclusions'),
  exclude: (body: { visitor?: string; ip?: string; excluded: boolean }) =>
    post<Exclusions>('/exclusions', body),
  tools: () => get<{ available: boolean; items: Tool[] }>('/mcp-tools'),
  call: (tool: string, args: object) =>
    post<Record<string, unknown>>('/mcp-tools', { tool, arguments: args }),
}
