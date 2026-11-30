/** 卡片与抽屉共用的纯格式化函数。不依赖 api.ts，避免与 router 的循环引用。 */

import type { AppSettings, JobPace } from './types'

const DAY_MS = 24 * 60 * 60 * 1000

export const EMPTY_SIGN = '这个人很神秘，什么都没写'

/** 距今的天数：「x 天前」，不足一天为「今天」，没有时间为「未知」。 */
export function daysAgoText(iso: string | null, now: Date = new Date()): string {
  if (!iso) return '未知'
  const days = Math.max(0, Math.floor((now.getTime() - new Date(iso).getTime()) / DAY_MS))
  return days === 0 ? '今天' : `${days} 天前`
}

/**
 * 活跃度：有最后投稿时间时为「x 天前」；否则有 quietSince（确认从这天起没有投稿）时为「超过 N 天未更新」；
 * 都没有为「未知」。
 */
export function activityText(
  lastUploadAt: string | null,
  quietSince: string | null,
  now: Date = new Date(),
): string {
  if (lastUploadAt) return daysAgoText(lastUploadAt, now)
  if (!quietSince) return '未知'
  const days = Math.max(0, Math.floor((now.getTime() - new Date(quietSince).getTime()) / DAY_MS))
  return `超过 ${days} 天未更新`
}

export function lastUpdateText(
  lastUploadAt: string | null,
  quietSince: string | null,
  now: Date = new Date(),
): string {
  return `最后更新：${activityText(lastUploadAt, quietSince, now)}`
}

type PaceSettings = Pick<
  AppSettings,
  'normalPaceMinSeconds' | 'normalPaceMaxSeconds' | 'nightPaceMinSeconds' | 'nightPaceMaxSeconds'
>

const DEFAULT_PACE: PaceSettings = {
  normalPaceMinSeconds: 3,
  normalPaceMaxSeconds: 8,
  nightPaceMinSeconds: 30,
  nightPaceMaxSeconds: 90,
}

/** 某种节奏下两次请求的平均间隔（秒）；设置还没加载时用后端默认值。 */
export function averagePaceSeconds(pace: JobPace, settings: PaceSettings | null | undefined): number {
  const s = settings ?? DEFAULT_PACE
  return pace === 'NIGHT'
    ? (s.nightPaceMinSeconds + s.nightPaceMaxSeconds) / 2
    : (s.normalPaceMinSeconds + s.normalPaceMaxSeconds) / 2
}

/** 任务耗时估算：人数 × 平均间隔。不足一小时为「约 X 分钟」，否则「约 X 小时」（10 小时内保留一位小数）。 */
export function durationEstimateText(count: number, averageSeconds: number): string {
  if (count <= 0) return ''
  const seconds = count * averageSeconds
  const minutes = Math.max(1, Math.ceil(seconds / 60))
  if (minutes < 60) return `约 ${minutes} 分钟`
  const hours = seconds / 3600
  const shown = hours < 10 ? Math.round(hours * 10) / 10 : Math.round(hours)
  return `约 ${shown} 小时`
}

/** 从 Content-Disposition 里取文件名，取不到时用 fallback。 */
export function filenameFromDisposition(header: string | null, fallback: string): string {
  const match = header?.match(/filename\*?=(?:UTF-8'')?"?([^";]+)"?/i)
  if (!match) return fallback
  try {
    return decodeURIComponent(match[1])
  } catch {
    return match[1]
  }
}

export function formatDate(iso: string | null): string {
  if (!iso) return ''
  const d = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** 整理页的「上次同步」提示：一小时内按分钟，一天内按小时，更早显示本地时间 yyyy-MM-dd HH:mm。 */
export function lastSyncedText(iso: string | null, now: Date = new Date()): string {
  if (!iso) return '尚未同步'
  const at = new Date(iso)
  const minutes = Math.max(0, Math.floor((now.getTime() - at.getTime()) / 60_000))
  if (minutes < 1) return '上次同步：刚刚'
  if (minutes < 60) return `上次同步：${minutes} 分钟前`
  if (minutes < 24 * 60) return `上次同步：${Math.floor(minutes / 60)} 小时前`
  const pad = (n: number) => String(n).padStart(2, '0')
  return `上次同步：${formatDate(iso)} ${pad(at.getHours())}:${pad(at.getMinutes())}`
}

export function formatDuration(seconds: number): string {
  if (seconds < 60) return `${seconds} 秒`
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  return s === 0 ? `${m} 分钟` : `${m} 分 ${s} 秒`
}

function toHttps(url: string): string {
  return url.replace(/^http:\/\//i, 'https://')
}

/** B 站图片缩略图：追加 `@{w}w_{h}h_1c.webp` 让 CDN 返回小图。 */
export function coverThumb(url: string | null | undefined, width: number, height: number): string {
  if (!url) return ''
  const https = toHttps(url)
  return https.includes('@') ? https : `${https}@${width}w_${height}h_1c.webp`
}

export function hasFace(face: string | null | undefined): boolean {
  return !!face && !/\/noface\.(jpg|gif|png)/i.test(face)
}

export function initialOf(name: string | null | undefined): string {
  const first = Array.from(name ?? '')[0]
  return first ? first.toUpperCase() : '?'
}

/** 首字母色块的色相，由 mid 决定，同一个人始终同色。 */
const HUES = [340, 200, 35, 150, 265, 15, 180, 300]
export function hueOf(seed: number): number {
  return HUES[Math.abs(seed) % HUES.length]
}

export function chunk<T>(items: T[], size: number): T[][] {
  const result: T[][] = []
  for (let i = 0; i < items.length; i += size) result.push(items.slice(i, i + size))
  return result
}

/** ISO-8601 时间 a 是否早于 b；小数秒位数可以不同（后端给到纳秒，Date 只到毫秒）。 */
export function isEarlierInstant(a: string, b: string): boolean {
  const ms = Date.parse(a) - Date.parse(b)
  if (ms !== 0) return ms < 0
  return subMillisecondNanos(a) < subMillisecondNanos(b)
}

/** 毫秒以下的纳秒数（0–999999） */
function subMillisecondNanos(iso: string): number {
  const fraction = /\.(\d+)/.exec(iso)?.[1] ?? ''
  return Number(fraction.padEnd(9, '0').slice(3, 9))
}
