import { QueryClient } from '@tanstack/vue-query'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const { api } = vi.hoisted(() => ({ api: vi.fn() }))
vi.mock('@/lib/api', () => ({ api }))

import { fetchUiKind } from './useAppInfo'

describe('fetchUiKind', () => {
  beforeEach(() => {
    api.mockReset()
  })

  it('还没有应用信息时先请求再返回界面形态', async () => {
    api.mockResolvedValue({ ui: 'WINDOW' })

    expect(await fetchUiKind(new QueryClient())).toBe('WINDOW')
    expect(api).toHaveBeenCalledWith('/api/app')
  })

  it('已有应用信息时不再请求', async () => {
    const client = new QueryClient()
    client.setQueryData(['app-info'], { ui: 'BROWSER' })

    expect(await fetchUiKind(client)).toBe('BROWSER')
    expect(api).not.toHaveBeenCalled()
  })

  it('请求失败时报错，而不是当成浏览器', async () => {
    api.mockRejectedValue(new Error('offline'))

    await expect(fetchUiKind(new QueryClient())).rejects.toThrow('offline')
  })
})
