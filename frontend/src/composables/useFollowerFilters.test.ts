import { describe, expect, it } from 'vitest'

import { defaultFollowerQuery, useFollowerFilters } from './useFollowerFilters'

describe('useFollowerFilters', () => {
  it('默认查询为全部、按关注时间倒序、第 1 页', () => {
    const { query } = useFollowerFilters()

    expect(query.value).toEqual(defaultFollowerQuery())
    expect(query.value.scope).toBe('ALL')
    expect(query.value.sort).toBe('FOLLOWED_DESC')
    expect(query.value.page).toBe(1)
  })

  it('setScope 切换范围、page 归 1，并保留 q 与其他筛选', () => {
    const { query, setScope } = useFollowerFilters()
    query.value.q = '老番'
    query.value.mutual = true
    query.value.inactiveMonths = 6
    query.value.page = 4

    setScope('GROUP', 42)

    expect(query.value.scope).toBe('GROUP')
    expect(query.value.tagId).toBe(42)
    expect(query.value.page).toBe(1)
    expect(query.value.q).toBe('老番')
    expect(query.value.mutual).toBe(true)
    expect(query.value.inactiveMonths).toBe(6)
  })

  it('setScope 不传 tagId 时清空 tagId', () => {
    const { query, setScope } = useFollowerFilters()
    setScope('GROUP', 42)

    setScope('UNGROUPED')

    expect(query.value.scope).toBe('UNGROUPED')
    expect(query.value.tagId).toBeNull()
  })

  it('reset 回到默认查询', () => {
    const { query, setScope, reset } = useFollowerFilters()
    setScope('GROUP', 7)
    query.value.q = 'abc'
    query.value.verified = true
    query.value.sort = 'NAME_ASC'

    reset()

    expect(query.value).toEqual(defaultFollowerQuery())
  })
})
