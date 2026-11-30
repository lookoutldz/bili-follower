import router from '@/router'

import { filenameFromDisposition } from './format'
import type { ErrorBody } from './types'

export class ApiError extends Error {
  status: number
  code: string
  retryAfterSeconds?: number

  constructor(status: number, code: string, message: string, retryAfterSeconds?: number) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.retryAfterSeconds = retryAfterSeconds
  }
}

export interface ApiInit {
  method?: string
  body?: unknown
  query?: Record<string, unknown>
}

type RiskListener = (error: ApiError) => void
const riskListeners = new Set<RiskListener>()

/** 订阅风控类错误（RISK_COOLDOWN / RISK_CONTROL），返回取消订阅函数。 */
export function onRiskError(listener: RiskListener): () => void {
  riskListeners.add(listener)
  return () => riskListeners.delete(listener)
}

const RISK_CODES = new Set(['RISK_COOLDOWN', 'RISK_CONTROL'])

export function isRiskCode(code: string | undefined | null): boolean {
  return !!code && RISK_CODES.has(code)
}

function notifyRisk(error: ApiError): void {
  riskListeners.forEach((listener) => listener(error))
}

/**
 * 把 200 响应体里携带的风控错误（如分组批量操作结果的 `error`）也转给风控提示。
 * 不是风控错误时什么都不做。
 */
export function emitRiskError(body: ErrorBody): void {
  if (!isRiskCode(body.code)) return
  notifyRisk(new ApiError(429, body.code, body.message, body.retryAfterSeconds ?? undefined))
}

function buildUrl(path: string, query?: Record<string, unknown>): string {
  if (!query) return path
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined || value === null) continue
    params.set(key, String(value))
  }
  const qs = params.toString()
  return qs ? `${path}?${qs}` : path
}

async function toApiError(response: Response): Promise<ApiError> {
  let code = 'INTERNAL_ERROR'
  let message = `请求失败（${response.status}）`
  let retryAfterSeconds: number | undefined
  try {
    const data = await response.json()
    if (typeof data?.code === 'string') code = data.code
    if (typeof data?.message === 'string') message = data.message
    if (typeof data?.retryAfterSeconds === 'number') retryAfterSeconds = data.retryAfterSeconds
  } catch {
    // 非 JSON 响应体，使用默认值
  }
  return new ApiError(response.status, code, message, retryAfterSeconds)
}

async function request(path: string, init: ApiInit = {}): Promise<Response> {
  const method = (init.method ?? 'GET').toUpperCase()
  // 每个请求都带上自定义头（GET 也要），后端据此拒绝其他网站发起的请求
  const headers = new Headers({ 'X-Bili-Follower': '1' })

  let body: BodyInit | undefined
  if (init.body instanceof FormData) {
    // 不设置 Content-Type，由浏览器带上 multipart 边界
    body = init.body
  } else if (init.body !== undefined) {
    headers.set('Content-Type', 'application/json')
    body = JSON.stringify(init.body)
  }

  const response = await fetch(buildUrl(path, init.query), { method, headers, body })

  if (!response.ok) {
    const error = await toApiError(response)
    if (response.status === 401 && error.code === 'NOT_LOGGED_IN') {
      void router.push('/login')
    }
    if (isRiskCode(error.code)) notifyRisk(error)
    throw error
  }
  return response
}

export async function api<T>(path: string, init: ApiInit = {}): Promise<T> {
  const response = await request(path, init)
  if (response.status === 204) return undefined as T
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

/** 下载文件：返回内容和 Content-Disposition 里的文件名（取不到时用 fallbackName）。 */
export async function apiBlob(path: string, fallbackName: string): Promise<{ blob: Blob; filename: string }> {
  const response = await request(path)
  const filename = filenameFromDisposition(response.headers.get('Content-Disposition'), fallbackName)
  return { blob: await response.blob(), filename }
}

/** 把 B 站图片地址的 http:// 升级为 https://。 */
export function httpsUrl(url: string | undefined | null): string {
  return url ? url.replace(/^http:\/\//i, 'https://') : ''
}
