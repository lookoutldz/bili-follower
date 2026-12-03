import { api, apiBlob } from '@/lib/api'
import type { UiKind } from '@/lib/types'

export type ExportOutcome =
  | { kind: 'downloaded'; filename: string }
  | { kind: 'saved'; path: string }
  | { kind: 'cancelled' }

/**
 * 导出关注列表。应用窗口（WebView）不支持 blob 下载，改由后端弹系统「另存为」；
 * 其他情况沿用浏览器下载。
 */
export async function exportFollowings(ui: UiKind): Promise<ExportOutcome> {
  if (ui === 'WINDOW') {
    const saved = await api<{ path: string } | undefined>('/api/export:save', { method: 'POST' })
    return saved ? { kind: 'saved', path: saved.path } : { kind: 'cancelled' }
  }
  const { blob, filename } = await apiBlob('/api/export', 'bili-follower.json')
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 0)
  return { kind: 'downloaded', filename }
}
