import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const { api, apiBlob } = vi.hoisted(() => ({ api: vi.fn(), apiBlob: vi.fn() }))
vi.mock('./api', () => ({ api, apiBlob }))

import { exportFollowings } from './exportFollowings'

describe('exportFollowings', () => {
  beforeEach(() => {
    api.mockReset()
    apiBlob.mockReset()
  })

  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  it('窗口模式调用另存为接口并返回路径', async () => {
    api.mockResolvedValue({ path: '/tmp/a.json' })

    const outcome = await exportFollowings('WINDOW')

    expect(outcome).toEqual({ kind: 'saved', path: '/tmp/a.json' })
    expect(api).toHaveBeenCalledWith('/api/export:save', { method: 'POST' })
    expect(apiBlob).not.toHaveBeenCalled()
  })

  it('窗口模式取消另存为时返回 cancelled', async () => {
    api.mockResolvedValue(undefined)

    expect(await exportFollowings('WINDOW')).toEqual({ kind: 'cancelled' })
  })

  it('浏览器模式沿用下载', async () => {
    apiBlob.mockResolvedValue({ blob: new Blob(['{}']), filename: 'x.json' })
    const createObjectURL = vi.fn(() => 'blob:x')
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    vi.stubGlobal('URL', { createObjectURL, revokeObjectURL: vi.fn() })

    const outcome = await exportFollowings('BROWSER')

    expect(outcome).toEqual({ kind: 'downloaded', filename: 'x.json' })
    expect(createObjectURL).toHaveBeenCalledTimes(1)
    expect(api).not.toHaveBeenCalled()
  })
})
