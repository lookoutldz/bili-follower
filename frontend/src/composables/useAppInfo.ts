import { queryOptions, useQuery, type QueryClient } from '@tanstack/vue-query'

import { api } from '@/lib/api'
import type { AppInfo, UiKind } from '@/lib/types'

/** 应用自身信息（目前只有界面形态）。运行期间不会变，所以不重新请求。 */
const appInfoQuery = queryOptions({
  queryKey: ['app-info'],
  queryFn: () => api<AppInfo>('/api/app'),
  staleTime: Infinity,
})

export function useAppInfo() {
  return useQuery(appInfoQuery)
}

/** 取当前界面形态，还没取到时先请求；请求失败则报错，不去猜。 */
export async function fetchUiKind(client: QueryClient): Promise<UiKind> {
  return (await client.ensureQueryData(appInfoQuery)).ui
}
