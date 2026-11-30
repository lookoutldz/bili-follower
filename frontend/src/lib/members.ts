import { formatDuration } from './format'
import type { GroupMembersResult } from './types'

/** 后端单次请求最多接受的 mid 数量。 */
export const MAX_MIDS_PER_REQUEST = 500

export function mergeResults(results: GroupMembersResult[]): GroupMembersResult {
  return {
    succeeded: results.flatMap((r) => r.succeeded),
    failed: results.flatMap((r) => r.failed),
    error: results.find((r) => r.error)?.error ?? null,
  }
}

export interface ResultSummary {
  ok: boolean
  title: string
  description?: string
}

/** 把批量操作结果转成 toast 文案。`action` 形如「移到「游戏」」。 */
export function summarizeResult(action: string, result: GroupMembersResult): ResultSummary {
  if (result.failed.length === 0) {
    return { ok: true, title: `已${action}：${result.succeeded.length} 人`, description: undefined }
  }
  const title = `${action}：成功 ${result.succeeded.length} 人，失败 ${result.failed.length} 人`
  const error = result.error
  if (!error) return { ok: false, title, description: undefined }
  if (error.code === 'RISK_COOLDOWN' || error.code === 'RISK_CONTROL') {
    const wait = error.retryAfterSeconds
      ? `请等待 ${formatDuration(error.retryAfterSeconds)}后再试`
      : '请稍后再试'
    return { ok: false, title, description: `${error.message}。触发了 B 站风控，${wait}` }
  }
  return { ok: false, title, description: error.message }
}

/**
 * 批量操作后的选择：操作对象正好是当前选择时，只保留失败的人方便重试；
 * 否则（例如拖动一张未选中的卡片）原样返回当前选择，不打断用户已有的多选。
 */
export function selectionAfterAction(selected: Set<number>, acted: number[], failed: number[]): Set<number> {
  const actedOnSelection = acted.length === selected.size && acted.every((mid) => selected.has(mid))
  return actedOnSelection ? new Set(failed) : selected
}
