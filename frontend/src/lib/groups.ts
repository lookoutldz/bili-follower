import type { FollowerScope, Group } from './types'
import { SPECIAL_TAG_ID } from './types'

export function groupKey(group: Pick<Group, 'kind' | 'tagId'>): string {
  return `${group.kind}:${group.tagId ?? ''}`
}

export function scopeOf(group: Group): { scope: FollowerScope; tagId: number | null } {
  switch (group.kind) {
    case 'ALL':
      return { scope: 'ALL', tagId: null }
    case 'UNGROUPED':
      return { scope: 'UNGROUPED', tagId: null }
    case 'SPECIAL_FOLLOW':
      return { scope: 'GROUP', tagId: SPECIAL_TAG_ID }
    case 'CUSTOM':
      return { scope: 'GROUP', tagId: group.tagId }
    case 'DEACTIVATED':
      return { scope: 'DEACTIVATED', tagId: null }
    case 'PENDING':
      return { scope: 'PENDING', tagId: null }
  }
}

export function groupForScope(
  groups: Group[],
  scope: FollowerScope,
  tagId: number | null,
): Group | undefined {
  return groups.find((g) => {
    const s = scopeOf(g)
    return s.scope === scope && (scope !== 'GROUP' || s.tagId === tagId)
  })
}

/** 拖到自定义分组 = 移动，拖到特别关注 = 加入；拖到当前所在分组或其他虚拟分组不做任何事。 */
export function canDropOn(target: Group, current: Group | undefined): boolean {
  if (target.kind !== 'CUSTOM' && target.kind !== 'SPECIAL_FOLLOW') return false
  return !current || groupKey(target) !== groupKey(current)
}

export const MAX_GROUP_NAME_LENGTH = 16

/** 侧栏发起的分组管理操作，交给 GroupDialogs 弹窗处理。 */
export type GroupAction =
  | { type: 'create' }
  | { type: 'rename'; group: Group }
  | { type: 'delete'; group: Group }
