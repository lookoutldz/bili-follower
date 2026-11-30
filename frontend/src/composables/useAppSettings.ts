import { useQuery } from '@tanstack/vue-query'

import { api } from '@/lib/api'
import type { AppSettings } from '@/lib/types'

/** 应用设置（请求节奏、单次上限等）。估算任务耗时和显示上限时都要用到。 */
export function useAppSettings() {
  return useQuery({
    queryKey: ['settings'],
    queryFn: () => api<AppSettings>('/api/settings'),
    staleTime: 60_000,
  })
}
