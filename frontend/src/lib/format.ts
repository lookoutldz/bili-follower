/** 卡片与抽屉共用的纯格式化函数。不依赖 api.ts，避免与 router 的循环引用。 */

const DAY_MS = 24 * 60 * 60 * 1000

export const EMPTY_SIGN = '这个人很神秘，什么都没写'

/** 距今的天数：「x 天前」，不足一天为「今天」，没有时间为「未知」。 */
export function daysAgoText(iso: string | null, now: Date = new Date()): string {
  if (!iso) return '未知'
  const days = Math.max(0, Math.floor((now.getTime() - new Date(iso).getTime()) / DAY_MS))
  return days === 0 ? '今天' : `${days} 天前`
}

export function lastUpdateText(lastUploadAt: string | null, now: Date = new Date()): string {
  return `最后更新：${daysAgoText(lastUploadAt, now)}`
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
