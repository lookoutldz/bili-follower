import { describe, expect, it, vi } from 'vitest'

vi.mock('@/router', () => ({ default: { push: vi.fn() } }))

import { ApiError, onRiskError } from './api'
import { mergeResults, runBatches, selectionAfterAction, summarizeResult } from './members'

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

describe('runBatches', () => {
  it('结果体里的风控错误也会通知风控提示', async () => {
    const listener = vi.fn()
    const unsubscribe = onRiskError(listener)
    try {
      const result = await runBatches([1, 2], async (batch) => ({
        succeeded: [],
        failed: batch,
        error: { code: 'RISK_CONTROL', message: '触发了 B 站风控', retryAfterSeconds: 3600 },
      }))

      expect(result.failed).toEqual([1, 2])
      expect(listener).toHaveBeenCalledTimes(1)
      const error = listener.mock.calls[0][0] as ApiError
      expect(error).toBeInstanceOf(ApiError)
      expect(error.code).toBe('RISK_CONTROL')
      expect(error.retryAfterSeconds).toBe(3600)
    } finally {
      unsubscribe()
    }
  })

  it('非风控错误不通知风控提示，并停止后续批次', async () => {
    const listener = vi.fn()
    const unsubscribe = onRiskError(listener)
    const send = vi.fn(async (batch: number[]) => ({
      succeeded: [],
      failed: batch,
      error: { code: 'BILIBILI_ERROR', message: 'B 站返回错误' },
    }))
    try {
      const mids = Array.from({ length: 501 }, (_, i) => i + 1)
      const result = await runBatches(mids, send)

      expect(send).toHaveBeenCalledTimes(1)
      expect(result.failed).toHaveLength(501)
      expect(listener).not.toHaveBeenCalled()
    } finally {
      unsubscribe()
    }
  })
})
