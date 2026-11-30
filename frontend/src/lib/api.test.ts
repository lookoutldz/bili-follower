import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const { push } = vi.hoisted(() => ({ push: vi.fn() }))
vi.mock('@/router', () => ({ default: { push } }))

import { ApiError, api, apiBlob } from './api'

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('api', () => {
  const fetchMock = vi.fn()

  beforeEach(() => {
    fetchMock.mockReset()
    push.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('POST 请求带 X-Bili-Follower 头和 JSON 体', async () => {
    fetchMock.mockResolvedValue(jsonResponse(200, { ok: true }))

    const result = await api<{ ok: boolean }>('/api/sync/followings', { method: 'POST', body: { a: 1 } })

    expect(result).toEqual({ ok: true })
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('/api/sync/followings')
    expect(init.method).toBe('POST')
    expect(new Headers(init.headers).get('X-Bili-Follower')).toBe('1')
    expect(new Headers(init.headers).get('Content-Type')).toBe('application/json')
    expect(init.body).toBe('{"a":1}')
  })

  it('FormData 体原样发送，不设置 Content-Type', async () => {
    fetchMock.mockResolvedValue(jsonResponse(200, { total: 0 }))
    const form = new FormData()
    form.append('file', new Blob(['{}'], { type: 'application/json' }), 'a.json')

    await api('/api/import/preview', { method: 'POST', body: form })

    const [, init] = fetchMock.mock.calls[0]
    expect(init.body).toBe(form)
    expect(new Headers(init.headers).get('Content-Type')).toBeNull()
    expect(new Headers(init.headers).get('X-Bili-Follower')).toBe('1')
  })

  it('GET 拼接 query 并忽略 undefined/null', async () => {
    fetchMock.mockResolvedValue(jsonResponse(200, []))

    await api('/api/followings', { query: { page: 2, q: 'abc', empty: undefined, none: null } })

    expect(fetchMock.mock.calls[0][0]).toBe('/api/followings?page=2&q=abc')
  })

  it('GET 请求同样带 X-Bili-Follower 头', async () => {
    fetchMock.mockResolvedValue(jsonResponse(200, {}))

    await api('/api/auth/me')

    const [, init] = fetchMock.mock.calls[0]
    expect(init.method).toBe('GET')
    expect(new Headers(init.headers).get('X-Bili-Follower')).toBe('1')
  })

  it('429 响应抛出 ApiError 并透传 retryAfterSeconds', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(429, { code: 'RISK_COOLDOWN', message: '冷却中', retryAfterSeconds: 120 }),
    )

    const error = await api('/api/x').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(429)
    expect((error as ApiError).code).toBe('RISK_COOLDOWN')
    expect((error as ApiError).retryAfterSeconds).toBe(120)
  })

  it('retryAfterSeconds 为 null 时保持 undefined', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(429, { code: 'RISK_COOLDOWN', message: '已停止', retryAfterSeconds: null }),
    )

    const error = (await api('/api/x').catch((e: unknown) => e)) as ApiError

    expect(error.retryAfterSeconds).toBeUndefined()
  })

  it('401 NOT_LOGGED_IN 跳转 /login', async () => {
    fetchMock.mockResolvedValue(jsonResponse(401, { code: 'NOT_LOGGED_IN', message: '未登录' }))

    await expect(api('/api/auth/me')).rejects.toMatchObject({ code: 'NOT_LOGGED_IN', status: 401 })
    expect(push).toHaveBeenCalledWith('/login')
  })

  it('非 JSON 错误体回退为 INTERNAL_ERROR', async () => {
    fetchMock.mockResolvedValue(new Response('oops', { status: 500 }))

    await expect(api('/api/x')).rejects.toMatchObject({ code: 'INTERNAL_ERROR', status: 500 })
  })

  it('204 返回 undefined', async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }))

    await expect(api('/api/auth/logout', { method: 'POST' })).resolves.toBeUndefined()
  })

  it('apiBlob 带自定义头，返回文件内容和 Content-Disposition 里的文件名', async () => {
    fetchMock.mockResolvedValue(
      new Response('{"followers":[]}', {
        status: 200,
        headers: { 'Content-Disposition': 'attachment; filename="bili-follower-20261130-1205.json"' },
      }),
    )

    const { blob, filename } = await apiBlob('/api/export', 'bili-follower.json')

    expect(filename).toBe('bili-follower-20261130-1205.json')
    expect(await blob.text()).toBe('{"followers":[]}')
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('/api/export')
    expect(new Headers(init.headers).get('X-Bili-Follower')).toBe('1')
  })

  it('apiBlob 失败时抛出带后端消息的 ApiError', async () => {
    fetchMock.mockResolvedValue(jsonResponse(500, { code: 'INTERNAL_ERROR', message: '导出失败' }))

    await expect(apiBlob('/api/export', 'x.json')).rejects.toMatchObject({ status: 500, message: '导出失败' })
  })
})
