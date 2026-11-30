import { useQuery } from '@tanstack/vue-query'

import { api } from '@/lib/api'

export interface Me {
  mid: number
  uname: string
  face: string
}

export function useMe() {
  return useQuery({
    queryKey: ['me'],
    queryFn: () => api<Me>('/api/auth/me'),
    staleTime: 5 * 60_000,
  })
}
