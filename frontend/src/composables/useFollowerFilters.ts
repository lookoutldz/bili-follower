import { ref, type Ref } from 'vue'

import type { FollowerScope, FollowerSort } from '@/lib/types'

export interface FollowerQuery {
  scope: FollowerScope
  tagId: number | null
  q: string
  mutual: boolean | null
  verified: boolean | null
  inactiveMonths: number | null
  sort: FollowerSort
  page: number
}

export function defaultFollowerQuery(): FollowerQuery {
  return {
    scope: 'ALL',
    tagId: null,
    q: '',
    mutual: null,
    verified: null,
    inactiveMonths: null,
    sort: 'FOLLOWED_DESC',
    page: 1,
  }
}

/** 关注列表的范围、筛选与排序。切换范围时回到第 1 页，但保留搜索词和其他筛选。 */
export function useFollowerFilters(): {
  query: Ref<FollowerQuery>
  setScope(scope: FollowerScope, tagId?: number | null): void
  reset(): void
} {
  const query = ref<FollowerQuery>(defaultFollowerQuery())

  function setScope(scope: FollowerScope, tagId: number | null = null): void {
    query.value = { ...query.value, scope, tagId, page: 1 }
  }

  function reset(): void {
    query.value = defaultFollowerQuery()
  }

  return { query, setScope, reset }
}
