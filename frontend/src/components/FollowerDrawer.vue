<script setup lang="ts">
import { BadgeCheckIcon, ExternalLinkIcon, FilmIcon, RefreshCwIcon } from '@lucide/vue'
import { useMutation, useQuery, useQueryClient } from '@tanstack/vue-query'
import { computed } from 'vue'
import { toast } from 'vue-sonner'

import FollowerBadges from '@/components/FollowerBadges.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { Button, buttonVariants } from '@/components/ui/button'
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from '@/components/ui/sheet'
import { Skeleton } from '@/components/ui/skeleton'
import { useGroups } from '@/composables/useGroups'
import { api } from '@/lib/api'
import { activityText, coverThumb, EMPTY_SIGN, formatDate } from '@/lib/format'
import { cn } from '@/lib/utils'
import type { Follower } from '@/lib/types'
import { SPECIAL_TAG_ID } from '@/lib/types'

// 列表里的卡片先显示，详情（最多 10 个视频）加载完后替换。
const follower = defineModel<Follower | null>('follower', { required: true })

const mid = computed(() => follower.value?.mid ?? null)
const detail = useQuery({
  queryKey: computed(() => ['follower', mid.value]),
  queryFn: () => api<Follower>(`/api/followers/${mid.value}`),
  enabled: computed(() => mid.value !== null),
})
const { data: groups } = useGroups()

const shown = computed(() => (detail.data.value?.mid === mid.value ? detail.data.value : follower.value))

const groupNames = computed(() => {
  const f = shown.value
  if (!f) return []
  const names = new Map((groups.value ?? []).filter((g) => g.tagId !== null).map((g) => [g.tagId, g.name]))
  const list = f.tagIds
    .filter((id) => id !== SPECIAL_TAG_ID && id !== 0)
    .map((id) => names.get(id) ?? `分组 ${id}`)
  return list.length ? list : ['未分组']
})

// 单独查这个人的投稿（一次 B 站请求），完成后更新抽屉和列表
const queryClient = useQueryClient()
const refresh = useMutation({
  mutationFn: (target: number) => api<Follower>(`/api/followers/${target}/uploads:refresh`, { method: 'POST' }),
  onSuccess: (updated) => {
    queryClient.setQueryData(['follower', updated.mid], updated)
    void queryClient.invalidateQueries({ queryKey: ['followers'] })
    void queryClient.invalidateQueries({ queryKey: ['pending-unfollows'] })
    toast.success(updated.recentVideos.length ? `已刷新「${updated.uname}」的投稿` : `「${updated.uname}」还没有投稿`)
  },
  onError: (error) => toast.error('刷新投稿失败', { description: error.message }),
})
const refreshing = computed(() => refresh.isPending.value && refresh.variables.value === mid.value)

function close(open: boolean): void {
  if (!open) follower.value = null
}
</script>

<template>
  <Sheet :open="follower !== null" @update:open="close">
    <SheetContent class="w-full gap-0 overflow-y-auto p-0 data-[side=right]:sm:max-w-md">
      <template v-if="shown">
        <SheetHeader class="relative gap-0 border-b px-6 pt-8 pb-6">
          <div
            class="pointer-events-none absolute inset-x-0 top-0 h-24 bg-gradient-to-b from-accent to-transparent"
            aria-hidden="true"
          />
          <UserAvatar
            :face="shown.face"
            :name="shown.uname"
            :seed="shown.mid"
            class="relative size-20 text-2xl ring-4 ring-popover"
          />
          <SheetTitle class="relative mt-4 text-xl font-semibold tracking-tight break-all">
            {{ shown.uname }}
          </SheetTitle>
          <SheetDescription class="relative mt-1 tabular-nums">UID {{ shown.mid }}</SheetDescription>
          <FollowerBadges :follower="shown" class="relative mt-3" />
          <a
            :href="`https://space.bilibili.com/${shown.mid}`"
            target="_blank"
            rel="noopener noreferrer"
            :class="buttonVariants({ variant: 'default', size: 'lg' }) + ' relative mt-5 w-fit px-3'"
          >
            在 B 站打开
            <ExternalLinkIcon />
          </a>
        </SheetHeader>

        <div class="flex flex-col gap-6 px-6 py-6 text-sm">
          <section>
            <h3 class="mb-1.5 text-xs text-muted-foreground">签名</h3>
            <p
              :class="[
                'leading-6 break-all whitespace-pre-line',
                shown.sign.trim() ? '' : 'text-muted-foreground italic',
              ]"
            >
              {{ shown.sign.trim() || EMPTY_SIGN }}
            </p>
          </section>

          <section v-if="shown.officialDesc">
            <h3 class="mb-1.5 text-xs text-muted-foreground">认证</h3>
            <p class="flex items-start gap-1.5 leading-6">
              <BadgeCheckIcon class="mt-1 size-4 shrink-0 text-sky-500" />
              {{ shown.officialDesc }}
            </p>
          </section>

          <section>
            <h3 class="mb-2 text-xs text-muted-foreground">所在分组</h3>
            <ul class="flex flex-wrap gap-1.5">
              <li
                v-if="shown.isSpecial"
                class="rounded-lg bg-amber-500/12 px-2 py-1 text-xs text-amber-700 dark:bg-amber-400/15 dark:text-amber-300"
              >
                特别关注
              </li>
              <li v-for="name in groupNames" :key="name" class="rounded-lg bg-muted px-2 py-1 text-xs">
                {{ name }}
              </li>
            </ul>
          </section>

          <dl class="grid grid-cols-2 gap-3">
            <div class="rounded-xl bg-muted/60 px-3 py-2.5">
              <dt class="text-xs text-muted-foreground">关注于</dt>
              <dd class="mt-0.5 font-medium tabular-nums">{{ formatDate(shown.followedAt) || '未知' }}</dd>
            </div>
            <div class="rounded-xl bg-muted/60 px-3 py-2.5">
              <dt class="text-xs text-muted-foreground">最后更新</dt>
              <dd class="mt-0.5 font-medium tabular-nums">
                {{ activityText(shown.lastUploadAt, shown.quietSince) }}
              </dd>
            </div>
          </dl>

          <section>
            <h3 class="mb-2 flex items-center justify-between gap-2 text-xs text-muted-foreground">
              <span>
                最近投稿
                <span v-if="shown.recentVideos.length" class="ml-1 tabular-nums">{{ shown.recentVideos.length }} 个</span>
              </span>
              <Button
                variant="ghost"
                size="xs"
                class="-mr-2 text-muted-foreground"
                :disabled="refreshing"
                :aria-busy="refreshing"
                title="从 B 站重新获取这个人的投稿"
                @click="refresh.mutate(shown.mid)"
              >
                <RefreshCwIcon :class="cn(refreshing && 'animate-spin')" />
                {{ refreshing ? '刷新中…' : '刷新投稿' }}
              </Button>
            </h3>
            <div v-if="detail.isLoading.value" class="flex flex-col gap-3">
              <div v-for="i in 3" :key="i" class="flex gap-3">
                <Skeleton class="h-[68px] w-[120px] rounded-lg" />
                <div class="flex flex-1 flex-col gap-2 pt-1">
                  <Skeleton class="h-3 w-full" />
                  <Skeleton class="h-3 w-1/2" />
                </div>
              </div>
            </div>
            <ul v-else-if="shown.recentVideos.length" class="flex flex-col gap-1">
              <li v-for="video in shown.recentVideos" :key="video.bvid">
                <a
                  :href="`https://www.bilibili.com/video/${video.bvid}`"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="-mx-2 flex gap-3 rounded-xl p-2 outline-none transition-colors hover:bg-muted focus-visible:ring-3 focus-visible:ring-ring/50"
                >
                  <img
                    :src="coverThumb(video.cover, 320, 180)"
                    alt=""
                    referrerpolicy="no-referrer"
                    loading="lazy"
                    class="h-[68px] w-[120px] shrink-0 rounded-lg bg-muted object-cover"
                  />
                  <span class="flex min-w-0 flex-col gap-1 py-0.5">
                    <span class="line-clamp-2 leading-5">{{ video.title }}</span>
                    <span class="text-xs text-muted-foreground tabular-nums">{{ formatDate(video.pubAt) }}</span>
                  </span>
                </a>
              </li>
            </ul>
            <div
              v-else
              class="flex flex-col items-center gap-1.5 rounded-xl border border-dashed py-8 text-xs text-muted-foreground"
            >
              <FilmIcon class="size-4 opacity-60" />
              还没有同步到投稿
            </div>
          </section>
        </div>
      </template>
    </SheetContent>
  </Sheet>
</template>
