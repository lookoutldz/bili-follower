<script setup lang="ts">
import { RefreshCwIcon } from '@lucide/vue'
import { useMutation, useQuery, useQueryClient } from '@tanstack/vue-query'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { toast } from 'vue-sonner'

import { Button } from '@/components/ui/button'
import { api } from '@/lib/api'
import { lastSyncedText } from '@/lib/format'
import type { SyncResult, SyncStatus } from '@/lib/types'
import { cn } from '@/lib/utils'

// 重新从 B 站拉取关注与分组。在 B 站网页上改过分组后需要先同步，否则本地数据可能过期。
const queryClient = useQueryClient()
const now = ref(new Date())
let timer: number | undefined
onMounted(() => {
  timer = window.setInterval(() => (now.value = new Date()), 30_000)
})
onBeforeUnmount(() => window.clearInterval(timer))

const status = useQuery({
  queryKey: ['sync-status'],
  queryFn: () => api<SyncStatus>('/api/sync/status'),
})

const label = computed(() =>
  status.data.value ? lastSyncedText(status.data.value.lastSyncedAt, now.value) : '',
)

const sync = useMutation({
  mutationFn: () => api<SyncResult>('/api/sync/followings', { method: 'POST' }),
  onSuccess: (result) => {
    if (result.incomplete) {
      toast.warning('同步不完整（B 站返回的关注列表不全），本次未删除任何本地数据')
      return
    }
    const removed = result.removed > 0 ? `，移除 ${result.removed} 个已取关的人` : ''
    toast.success(`同步完成：${result.followers} 个关注，${result.groups} 个分组${removed}`)
  },
  onError: (error) => {
    toast.error('同步失败', { description: error instanceof Error ? error.message : undefined })
  },
  onSettled: async () => {
    await Promise.all(
      [['groups'], ['followers'], ['follower'], ['pending-unfollows'], ['sync-status']].map((queryKey) =>
        queryClient.invalidateQueries({ queryKey }),
      ),
    )
  },
})

const syncing = computed(() => sync.isPending.value)
</script>

<template>
  <div class="flex items-center gap-2">
    <span v-if="label" class="hidden text-xs whitespace-nowrap text-muted-foreground md:inline">{{ label }}</span>
    <Button
      variant="outline"
      class="h-9 rounded-xl bg-card px-3"
      :disabled="syncing"
      :aria-busy="syncing"
      title="从 B 站重新拉取关注和分组"
      @click="sync.mutate()"
    >
      <RefreshCwIcon :class="cn(syncing && 'animate-spin')" />
      {{ syncing ? '同步中…' : '同步' }}
    </Button>
  </div>
</template>
