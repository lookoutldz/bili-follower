import { describe, expect, it } from 'vitest'

import { mergeResults, selectionAfterAction, summarizeResult } from './members'

describe('mergeResults', () => {
  it('合并多批结果，保留第一个错误', () => {
    const merged = mergeResults([
      { succeeded: [1, 2], failed: [], error: null },
      { succeeded: [3], failed: [4], error: { code: 'BILIBILI_ERROR', message: 'B 站返回错误' } },
    ])

    expect(merged).toEqual({
      succeeded: [1, 2, 3],
      failed: [4],
      error: { code: 'BILIBILI_ERROR', message: 'B 站返回错误' },
    })
  })
})

describe('summarizeResult', () => {
  it('全部成功', () => {
    expect(summarizeResult('移到「游戏」', { succeeded: [1, 2], failed: [], error: null })).toEqual({
      ok: true,
      title: '已移到「游戏」：2 人',
      description: undefined,
    })
  })

  it('部分失败时列出失败人数与原因', () => {
    const summary = summarizeResult('加入「游戏」', {
      succeeded: [1],
      failed: [2, 3],
      error: { code: 'BILIBILI_ERROR', message: 'B 站返回错误' },
    })

    expect(summary.ok).toBe(false)
    expect(summary.title).toBe('加入「游戏」：成功 1 人，失败 2 人')
    expect(summary.description).toBe('B 站返回错误')
  })

  it('风控失败时提示冷却时间', () => {
    const summary = summarizeResult('移到「游戏」', {
      succeeded: [],
      failed: [1],
      error: { code: 'RISK_COOLDOWN', message: '操作太频繁', retryAfterSeconds: 300 },
    })

    expect(summary.description).toBe('操作太频繁。触发了 B 站风控，请等待 5 分钟后再试')
  })

  it('风控没有冷却时间时提示稍后重试', () => {
    const summary = summarizeResult('移到「游戏」', {
      succeeded: [],
      failed: [1],
      error: { code: 'RISK_CONTROL', message: '风控' },
    })

    expect(summary.description).toBe('风控。触发了 B 站风控，请稍后再试')
  })
})

describe('selectionAfterAction', () => {
  it('对整个已选集合操作后只保留失败的人', () => {
    const next = selectionAfterAction(new Set([1, 2, 3]), [3, 1, 2], [2])

    expect([...next]).toEqual([2])
  })

  it('对未选中的单张卡片操作时不改动已有选择', () => {
    const selected = new Set([1, 2, 3])

    const next = selectionAfterAction(selected, [9], [9])

    expect([...next].sort()).toEqual([1, 2, 3])
  })

  it('操作的是已选集合的一部分时也不改动选择', () => {
    const next = selectionAfterAction(new Set([1, 2, 3]), [1], [])

    expect([...next].sort()).toEqual([1, 2, 3])
  })
})
