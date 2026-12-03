import { useQuery } from '@tanstack/vue-query'

import { api } from '@/lib/api'
import type { AppInfo } from '@/lib/types'

/** 应用自身信息（目前只有界面形态）。运行期间不会变，所以不重新请求。 */
export function useAppInfo() {
  return useQuery({
    queryKey: ['app-info'],
    queryFn: () => api<AppInfo>('/api/app'),
    staleTime: Infinity,
  })
}
