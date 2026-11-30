import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { connectEvents, parseSse } from './events'

describe('parseSse', () => {
  it('解析一个完整事件', () => {
    const { events, carry } = parseSse('event: job\ndata: {"id":1}\n\n', '')

    expect(events).toEqual([{ event: 'job', data: '{"id":1}' }])
    expect(carry).toBe('')
  })

  it('冒号后没有空格也能解析', () => {
    const { events } = parseSse('event:gate\ndata:{"mode":"OPEN"}\n\n', '')

    expect(events).toEqual([{ event: 'gate', data: '{"mode":"OPEN"}' }])
  })

  it('跨块拆分的事件由 carry 接上', () => {
    const first = parseSse('event: jo', '')
    expect(first.events).toEqual([])

    const second = parseSse('b\ndata: {"a":', first.carry)
    expect(second.events).toEqual([])

    const third = parseSse('1}\n\n', second.carry)
    expect(third.events).toEqual([{ event: 'job', data: '{"a":1}' }])
    expect(third.carry).toBe('')
  })

  it('一个块里有多个事件，最后不完整的留在 carry', () => {
    const { events, carry } = parseSse('event: gate\ndata: 1\n\nevent: job\ndata: 2\n\nevent: jo', '')

    expect(events).toEqual([
      { event: 'gate', data: '1' },
      { event: 'job', data: '2' },
    ])
    expect(carry).toBe('event: jo')
  })

  it('忽略注释心跳', () => {
    const { events } = parseSse(':ping\n\n:ping\n\nevent: job\ndata: 1\n\n', '')

    expect(events).toEqual([{ event: 'job', data: '1' }])
  })

  it('多行 data 用换行连接', () => {
    const { events } = parseSse('event: job\ndata: a\ndata: b\n\n', '')

    expect(events).toEqual([{ event: 'job', data: 'a\nb' }])
  })

  it('支持 CRLF 换行', () => {
    const { events } = parseSse('event: job\r\ndata: 1\r\n\r\n', '')

    expect(events).toEqual([{ event: 'job', data: '1' }])
  })
})

function streamOf(...chunks: string[]): Response {
  const encoder = new TextEncoder()
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const c of chunks) controller.enqueue(encoder.encode(c))
      controller.close()
    },
  })
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } })
}

describe('connectEvents', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  function handlers() {
    return { job: vi.fn(), gate: vi.fn(), onReconnect: vi.fn() }
  }

  it('带自定义头请求，并分发 gate 和 job 事件', async () => {
    const fetchMock = vi.fn(async () =>
      streamOf(
        'event: gate\ndata: {"mode":"OPEN","cooldownUntil":null,"retryAfterSeconds":null,"consecutiveHits":0}\n\n',
        ':ping\n\nevent: job\ndata: {"id":7,"status":"RUNNING"}\n\n',
      ),
    )
    vi.stubGlobal('fetch', fetchMock)
    const h = handlers()

    const close = connectEvents(h)
    await vi.advanceTimersByTimeAsync(0)

    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit]
    expect(url).toBe('/api/events')
    expect(init.headers).toMatchObject({ 'X-Bili-Follower': '1', Accept: 'text/event-stream' })
    expect(h.gate).toHaveBeenCalledWith(expect.objectContaining({ mode: 'OPEN' }))
    expect(h.job).toHaveBeenCalledWith({ id: 7, status: 'RUNNING' })
    expect(h.onReconnect).toHaveBeenCalledTimes(1)
    close()
  })

  it('流结束 3 秒后重连，每次连上都调用 onReconnect', async () => {
    const fetchMock = vi.fn(async () => streamOf(':ping\n\n'))
    vi.stubGlobal('fetch', fetchMock)
    const h = handlers()

    const close = connectEvents(h)
    await vi.advanceTimersByTimeAsync(0)
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(h.onReconnect).toHaveBeenCalledTimes(1)

    await vi.advanceTimersByTimeAsync(2999)
    expect(fetchMock).toHaveBeenCalledTimes(1)

    await vi.advanceTimersByTimeAsync(1)
    expect(fetchMock).toHaveBeenCalledTimes(2)
    expect(h.onReconnect).toHaveBeenCalledTimes(2)
    close()
  })

  it('请求失败或非 2xx 同样 3 秒后重试，且不调用 onReconnect', async () => {
    const fetchMock = vi
      .fn()
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce(new Response('x', { status: 502 }))
      .mockImplementation(async () => streamOf(':ping\n\n'))
    vi.stubGlobal('fetch', fetchMock)
    const h = handlers()

    const close = connectEvents(h)
    await vi.advanceTimersByTimeAsync(0)
    expect(h.onReconnect).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(3000)
    expect(fetchMock).toHaveBeenCalledTimes(2)
    expect(h.onReconnect).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(3000)
    expect(fetchMock).toHaveBeenCalledTimes(3)
    expect(h.onReconnect).toHaveBeenCalledTimes(1)
    close()
  })

  it('关闭后不再重连', async () => {
    const fetchMock = vi.fn(async () => streamOf(':ping\n\n'))
    vi.stubGlobal('fetch', fetchMock)
    const h = handlers()

    const close = connectEvents(h)
    await vi.advanceTimersByTimeAsync(0)
    close()
    await vi.advanceTimersByTimeAsync(10_000)

    expect(fetchMock).toHaveBeenCalledTimes(1)
  })
})
