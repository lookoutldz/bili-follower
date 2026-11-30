import { useQuery } from '@tanstack/vue-query'

import { api } from '@/lib/api'
import type { Group } from '@/lib/types'

export function useGroups() {
  return useQuery({
    queryKey: ['groups'],
    queryFn: () => api<Group[]>('/api/groups'),
  })
}
