import { onScopeDispose, ref, type Ref } from 'vue'

/** 每秒更新一次的当前时间戳（毫秒），随所在作用域销毁而停止。 */
export function useNow(intervalMs = 1000): Ref<number> {
  const now = ref(Date.now())
  const timer = window.setInterval(() => {
    now.value = Date.now()
  }, intervalMs)
  onScopeDispose(() => window.clearInterval(timer))
  return now
}

/** 距离 ISO 时间点还剩多少秒（向上取整，最小 0）。 */
export function secondsUntil(iso: string | null | undefined, now: number): number {
  if (!iso) return 0
  return Math.max(0, Math.ceil((new Date(iso).getTime() - now) / 1000))
}

/** mm:ss，超过一小时为 h:mm:ss。 */
export function formatClock(totalSeconds: number): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  const h = Math.floor(totalSeconds / 3600)
  const m = Math.floor((totalSeconds % 3600) / 60)
  const s = totalSeconds % 60
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${pad(m)}:${pad(s)}`
}
