import { describe, expect, it } from 'vitest'

import { canDropOn, groupForScope, scopeOf } from './groups'
import type { Group } from './types'

const groups: Group[] = [
  { kind: 'ALL', tagId: null, name: '全部', count: 3 },
  { kind: 'UNGROUPED', tagId: 0, name: '未分组', count: 1 },
  { kind: 'SPECIAL_FOLLOW', tagId: -10, name: '特别关注', count: 1 },
  { kind: 'CUSTOM', tagId: 7, name: '游戏', count: 2 },
  { kind: 'DEACTIVATED', tagId: null, name: '已注销', count: 0 },
  { kind: 'PENDING', tagId: null, name: '待取关', count: 0 },
]

describe('scopeOf', () => {
  it('把侧栏分组映射成关注列表的 scope', () => {
    expect(scopeOf(groups[0])).toEqual({ scope: 'ALL', tagId: null })
    expect(scopeOf(groups[1])).toEqual({ scope: 'UNGROUPED', tagId: null })
    expect(scopeOf(groups[2])).toEqual({ scope: 'GROUP', tagId: -10 })
    expect(scopeOf(groups[3])).toEqual({ scope: 'GROUP', tagId: 7 })
    expect(scopeOf(groups[4])).toEqual({ scope: 'DEACTIVATED', tagId: null })
    expect(scopeOf(groups[5])).toEqual({ scope: 'PENDING', tagId: null })
  })
})

describe('groupForScope', () => {
  it('按 scope 找回侧栏分组', () => {
    expect(groupForScope(groups, 'GROUP', 7)?.name).toBe('游戏')
    expect(groupForScope(groups, 'GROUP', -10)?.kind).toBe('SPECIAL_FOLLOW')
    expect(groupForScope(groups, 'UNGROUPED', null)?.kind).toBe('UNGROUPED')
    expect(groupForScope(groups, 'GROUP', 99)).toBeUndefined()
  })
})

describe('canDropOn', () => {
  it('只允许拖到其他自定义分组或特别关注', () => {
    const current = groups[3]
    expect(canDropOn(groups[3], current)).toBe(false)
    expect(canDropOn({ ...groups[3], tagId: 8 }, current)).toBe(true)
    expect(canDropOn(groups[2], current)).toBe(true)
    expect(canDropOn(groups[2], groups[2])).toBe(false)
    for (const g of [groups[0], groups[1], groups[4], groups[5]]) expect(canDropOn(g, current)).toBe(false)
  })
})
