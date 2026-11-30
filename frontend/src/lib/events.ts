/** 后端事件流（SSE）客户端。不依赖 api.ts，避免与 router 的循环引用。 */
import type { GateStatus, Job } from './types'

export interface SseEvent {
  event: string
  data: string
}

/**
 * 增量解析 SSE 文本。`carry` 是上一次返回的未完成片段；
 * 事件以空行结束，以冒号开头的行是注释（心跳），多行 `data` 用换行连接。
 */
export function parseSse(chunk: string, carry: string): { events: SseEvent[]; carry: string } {
  const text = (carry + chunk).replace(/\r\n/g, '\n')
  const blocks = text.split('\n\n')
  const rest = blocks.pop() ?? ''
  const events: SseEvent[] = []
  for (const block of blocks) {
    let event = 'message'
    const data: string[] = []
    for (const line of block.split('\n')) {
      if (line === '' || line.startsWith(':')) continue
      const colon = line.indexOf(':')
      const field = colon === -1 ? line : line.slice(0, colon)
      let value = colon === -1 ? '' : line.slice(colon + 1)
      if (value.startsWith(' ')) value = value.slice(1)
      if (field === 'event') event = value
      else if (field === 'data') data.push(value)
    }
    if (data.length > 0) events.push({ event, data: data.join('\n') })
  }
  return { events, carry: rest }
}

export interface EventHandlers {
  job(job: Job): void
  gate(gate: GateStatus): void
  /** 每次（重新）连上事件流后调用，用于重新拉取全量状态。 */
  onReconnect(): void
}

const RECONNECT_DELAY_MS = 3000

function dispatch(event: SseEvent, handlers: EventHandlers): void {
  let payload: unknown
  try {
    payload = JSON.parse(event.data)
  } catch {
    return
  }
  if (event.event === 'job') handlers.job(payload as Job)
  else if (event.event === 'gate') handlers.gate(payload as GateStatus)
}

/** 连接 `/api/events`，断线 3 秒后重连。返回关闭函数。 */
export function connectEvents(handlers: EventHandlers): () => void {
  let closed = false
  let timer: ReturnType<typeof setTimeout> | undefined
  const controller = new AbortController()

  async function run(): Promise<void> {
    try {
      const response = await fetch('/api/events', {
        headers: { 'X-Bili-Follower': '1', Accept: 'text/event-stream' },
        signal: controller.signal,
      })
      if (!response.ok || !response.body) throw new Error(`HTTP ${response.status}`)
      handlers.onReconnect()
      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let carry = ''
      for (;;) {
        const { done, value } = await reader.read()
        if (done) break
        const parsed = parseSse(decoder.decode(value, { stream: true }), carry)
        carry = parsed.carry
        for (const event of parsed.events) dispatch(event, handlers)
      }
    } catch {
      // 网络中断或服务重启：交给下面的重连
    }
    if (!closed) timer = setTimeout(() => void run(), RECONNECT_DELAY_MS)
  }

  void run()

  return () => {
    closed = true
    clearTimeout(timer)
    controller.abort()
  }
}
