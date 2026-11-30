import { QueryClient } from '@tanstack/vue-query'

import { ApiError } from '@/lib/api'

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      refetchOnWindowFocus: false,
      staleTime: 30_000,
      // 业务错误（未登录、风控等）重试没有意义
      retry: (count, error) => !(error instanceof ApiError) && count < 2,
    },
  },
})
