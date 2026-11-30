import { beforeEach, describe, expect, it, vi } from 'vitest'

import type { EventHandlers } from '@/lib/events'
import type { GateStatus, Job } from '@/lib/types'

const close = vi.fn()
let handlers: EventHandlers
const connectEvents = vi.fn((h: EventHandlers) => {
  handlers = h
  return close
})
const api = vi.fn()
const invalidateQueries = vi.fn()

vi.mock('@/lib/events', () => ({ connectEvents }))
vi.mock('@/lib/api', () => ({ api }))
vi.mock('@/lib/queryClient', () => ({ queryClient: { invalidateQueries } }))

function job(partial: Partial<Job>): Job {
  return {
    id: 1,
    type: 'SYNC_FEED',
    status: 'RUNNING',
    pace: 'NORMAL',
    total: 10,
    done: 0,
    failed: 0,
    message: null,
    createdAt: '2026-01-01T00:00:00Z',
    startedAt: null,
    finishedAt: null,
    cooldownUntil: null,
    updatedAt: '2026-01-01T00:00:00Z',
    ...partial,
  }
}

const openGate: GateStatus = { mode: 'OPEN', cooldownUntil: null, retryAfterSeconds: null, consecutiveHits: 0 }

async function fresh() {
  vi.resetModules()
  const mod = await import('./useLiveState')
  return mod.useLiveState()
}

describe('useLiveState', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('多次 start 只建立一个连接，最后一次 stop 才关闭', async () => {
    const live = await fresh()

    live.start()
    live.start()
    expect(connectEvents).toHaveBeenCalledTimes(1)

    live.stop()
    expect(close).not.toHaveBeenCalled()
    live.stop()
    expect(close).toHaveBeenCalledTimes(1)
  })

  it('任务结束事件刷新相关查询', async () => {
    const live = await fresh()
    live.start()

    handlers.job(job({ status: 'RUNNING' }))
    expect(invalidateQueries).not.toHaveBeenCalled()
    handlers.job(job({ status: 'DONE' }))

    const keys = invalidateQueries.mock.calls.map((c) => c[0].queryKey[0]).sort()
    expect(keys).toEqual(['follower', 'followers', 'groups', 'pending-unfollows'])
  })

  it('unfinishedTypes 列出还有未结束任务的类型（暂停与风控停止也算）', async () => {
    const live = await fresh()
    live.start()

    handlers.job(job({ id: 1, type: 'UNFOLLOW', status: 'PAUSED' }))
    handlers.job(job({ id: 2, type: 'SYNC_FEED', status: 'DONE' }))
    handlers.job(job({ id: 3, type: 'FETCH_UPLOADS', status: 'STOPPED_RISK' }))
    expect([...live.unfinishedTypes.value].sort()).toEqual(['FETCH_UPLOADS', 'UNFOLLOW'])

    handlers.job(job({ id: 1, type: 'UNFOLLOW', status: 'CANCELLED' }))
    expect([...live.unfinishedTypes.value]).toEqual(['FETCH_UPLOADS'])
  })

  it('比已有版本旧的任务被忽略，同一时间的照常应用', async () => {
    const live = await fresh()
    live.start()

    handlers.job(job({ status: 'PAUSED', updatedAt: '2026-01-01T00:00:05.000200Z' }))
    live.applyJob(job({ status: 'COOLDOWN', updatedAt: '2026-01-01T00:00:05.0001Z' }))
    expect(live.jobs.value.get(1)?.status).toBe('PAUSED')

    live.applyJob(job({ status: 'PAUSED', message: '同一版本', updatedAt: '2026-01-01T00:00:05.0002Z' }))
    expect(live.jobs.value.get(1)?.message).toBe('同一版本')

    handlers.job(job({ status: 'QUEUED', updatedAt: '2026-01-01T00:00:06Z' }))
    expect(live.jobs.value.get(1)?.status).toBe('QUEUED')
  })

  it('重连拉取的快照不会覆盖拉取期间收到的更新事件', async () => {
    const live = await fresh()
    live.start()
    let release!: (v: [Job[], GateStatus]) => void
    api.mockImplementation((path: string) =>
      path === '/api/jobs'
        ? new Promise<Job[]>((resolve) => {
            release = (v) => resolve(v[0])
          })
        : Promise.resolve(openGate),
    )

    handlers.onReconnect()
    handlers.job(job({ id: 1, status: 'RUNNING', done: 8 }))
    release([[job({ id: 1, status: 'RUNNING', done: 3 }), job({ id: 2, status: 'DONE' })] as Job[], openGate])
    await vi.waitFor(() => expect(live.loaded.value).toBe(true))

    expect(live.jobs.value.get(1)?.done).toBe(8)
    expect(live.jobs.value.get(2)?.status).toBe('DONE')
    expect(live.gate.value).toEqual(openGate)
  })
})
