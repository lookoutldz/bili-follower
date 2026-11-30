import { useQueryClient } from '@tanstack/vue-query'
import { ref, type Ref } from 'vue'
import { toast } from 'vue-sonner'

import { api, ApiError } from '@/lib/api'
import { chunk } from '@/lib/format'
import { MAX_MIDS_PER_REQUEST, mergeResults, summarizeResult } from '@/lib/members'
import type { ErrorBody, Group, GroupMembersResult } from '@/lib/types'

type MemberOp = 'move' | 'add' | 'remove'

function toErrorBody(error: unknown): ErrorBody {
  if (error instanceof ApiError) {
    return { code: error.code, message: error.message, retryAfterSeconds: error.retryAfterSeconds }
  }
  return { code: 'INTERNAL_ERROR', message: error instanceof Error ? error.message : '请求失败' }
}

/**
 * 分组成员与待取关的批量操作。超过 500 人时分批提交；某一批失败后停止，
 * 剩余的人都计为失败。操作结束后刷新分组计数、关注列表和待取关清单，并弹出结果提示。
 */
export function useMemberActions(): {
  busy: Ref<boolean>
  changeMembers(op: MemberOp, group: Group, mids: number[]): Promise<GroupMembersResult>
  addPending(mids: number[]): Promise<GroupMembersResult>
  removePending(mids: number[]): Promise<GroupMembersResult>
} {
  const queryClient = useQueryClient()
  const busy = ref(false)

  async function refresh(): Promise<void> {
    await Promise.all(
      [['groups'], ['followers'], ['follower'], ['pending-unfollows']].map((queryKey) =>
        queryClient.invalidateQueries({ queryKey }),
      ),
    )
  }

  async function runBatches(
    mids: number[],
    send: (batch: number[]) => Promise<GroupMembersResult>,
  ): Promise<GroupMembersResult> {
    const batches = chunk(mids, MAX_MIDS_PER_REQUEST)
    const results: GroupMembersResult[] = []
    for (let i = 0; i < batches.length; i++) {
      const rest = batches.slice(i + 1).flat()
      try {
        const result = await send(batches[i])
        results.push(result)
        if (result.error) {
          results.push({ succeeded: [], failed: rest, error: null })
          break
        }
      } catch (error) {
        results.push({ succeeded: [], failed: [...batches[i], ...rest], error: toErrorBody(error) })
        break
      }
    }
    return mergeResults(results)
  }

  async function run(
    action: string,
    mids: number[],
    send: (batch: number[]) => Promise<GroupMembersResult>,
  ): Promise<GroupMembersResult> {
    busy.value = true
    try {
      const result = await runBatches(mids, send)
      const summary = summarizeResult(action, result)
      if (summary.ok) toast.success(summary.title)
      else if (result.succeeded.length > 0) toast.warning(summary.title, { description: summary.description })
      else toast.error(summary.title, { description: summary.description })
      return result
    } finally {
      busy.value = false
      await refresh()
    }
  }

  const verbs: Record<MemberOp, string> = { move: '移到', add: '加入', remove: '移出' }

  function changeMembers(op: MemberOp, group: Group, mids: number[]) {
    return run(`${verbs[op]}「${group.name}」`, mids, (batch) =>
      api<GroupMembersResult>(`/api/groups/${group.tagId}/members:${op}`, {
        method: 'POST',
        body: { mids: batch },
      }),
    )
  }

  function pendingRequest(method: 'POST' | 'DELETE') {
    return async (batch: number[]): Promise<GroupMembersResult> => {
      await api<void>('/api/pending-unfollows', { method, body: { mids: batch } })
      return { succeeded: batch, failed: [], error: null }
    }
  }

  return {
    busy,
    changeMembers,
    addPending: (mids) => run('加入待取关', mids, pendingRequest('POST')),
    removePending: (mids) => run('移出待取关清单', mids, pendingRequest('DELETE')),
  }
}
