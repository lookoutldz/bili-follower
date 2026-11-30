import { useQueryClient } from '@tanstack/vue-query'
import { ref, type Ref } from 'vue'
import { toast } from 'vue-sonner'

import { api } from '@/lib/api'
import { runBatches, summarizeResult } from '@/lib/members'
import type { Group, GroupMembersResult } from '@/lib/types'

type MemberOp = 'move' | 'add' | 'remove'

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
