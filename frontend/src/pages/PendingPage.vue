<script setup lang="ts">
import { ListChecksIcon, RotateCwIcon, UndoIcon, UserMinusIcon } from '@lucide/vue'
import { useQuery } from '@tanstack/vue-query'
import { computed, ref } from 'vue'

import FollowerCard from '@/components/FollowerCard.vue'
import FollowerCardSkeleton from '@/components/FollowerCardSkeleton.vue'
import FollowerDrawer from '@/components/FollowerDrawer.vue'
import SelectionBar from '@/components/SelectionBar.vue'
import { Button } from '@/components/ui/button'
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from '@/components/ui/tooltip'
import { useMemberActions } from '@/composables/useMemberActions'
import { useSelection } from '@/composables/useSelection'
import { api } from '@/lib/api'
import { CARD_GAP, CARD_MIN_WIDTH } from '@/lib/layout'
import type { Follower } from '@/lib/types'

const pending = useQuery({
  queryKey: ['pending-unfollows'],
  queryFn: () => api<Follower[]>('/api/pending-unfollows'),
})
const items = computed(() => pending.data.value ?? [])

const selection = useSelection()
const actions = useMemberActions()
const drawer = ref<Follower | null>(null)

const allSelected = computed(
  () => items.value.length > 0 && items.value.every((f) => selection.selected.value.has(f.mid)),
)

function toggle(mid: number, event: MouseEvent): void {
  selection.toggle(mid, { shift: event.shiftKey, orderedMids: items.value.map((f) => f.mid) })
}

async function removeSelected(): Promise<void> {
  if (actions.busy.value) return
  const result = await actions.removePending([...selection.selected.value])
  selection.clear()
  selection.selectAll(result.failed)
}

const gridStyle = {
  gridTemplateColumns: `repeat(auto-fill, minmax(${CARD_MIN_WIDTH}px, 1fr))`,
  gap: `${CARD_GAP}px`,
}
</script>

<template>
  <div class="flex min-h-full flex-col">
    <header class="flex flex-wrap items-end gap-4 pb-6">
      <div class="min-w-0">
        <div class="flex items-baseline gap-2.5">
          <h1 class="text-[22px] leading-7 font-semibold tracking-tight">待取关</h1>
          <span v-if="pending.data.value" class="text-sm text-muted-foreground tabular-nums">
            {{ items.length }} 人
          </span>
        </div>
        <p class="mt-1 max-w-xl text-sm text-muted-foreground">
          准备取关的人先放在这里。清单只保存在本地，不会改动 B 站上的关注。
        </p>
      </div>
      <TooltipProvider :delay-duration="150">
        <Tooltip>
          <TooltipTrigger as-child>
            <span class="ml-auto inline-flex" tabindex="0">
              <Button disabled aria-describedby="unfollow-hint">
                <UserMinusIcon />
                执行取关
              </Button>
            </span>
          </TooltipTrigger>
          <TooltipContent id="unfollow-hint" side="bottom">后续版本提供</TooltipContent>
        </Tooltip>
      </TooltipProvider>
    </header>

    <div v-if="pending.isLoading.value" class="grid" :style="gridStyle" aria-busy="true" aria-label="加载中">
      <FollowerCardSkeleton v-for="i in 4" :key="i" />
    </div>

    <div v-else-if="pending.isError.value" role="alert" class="mx-auto mt-20 flex max-w-sm flex-col items-center gap-3 text-center">
      <div class="text-base font-medium">待取关清单没有加载出来</div>
      <p class="text-sm text-muted-foreground">{{ pending.error.value?.message }}</p>
      <Button variant="outline" @click="pending.refetch()">
        <RotateCwIcon />
        重试
      </Button>
    </div>

    <div v-else-if="items.length === 0" class="mx-auto mt-20 flex max-w-sm flex-col items-center gap-3 text-center">
      <div class="flex size-12 items-center justify-center rounded-2xl bg-accent text-primary">
        <UserMinusIcon class="size-6" />
      </div>
      <div class="text-base font-medium">清单是空的</div>
      <p class="text-sm text-muted-foreground">在整理页选中卡片，点底部的「加入待取关」就会出现在这里。</p>
    </div>

    <div v-else class="grid pb-28" :style="gridStyle">
      <FollowerCard
        v-for="follower in items"
        :key="follower.mid"
        :follower="follower"
        :selected="selection.selected.value.has(follower.mid)"
        :selecting="selection.count.value > 0"
        @toggle="toggle(follower.mid, $event)"
        @open="drawer = follower"
      />
    </div>

    <div class="pointer-events-none sticky bottom-6 mt-auto flex justify-center">
      <SelectionBar :count="selection.count.value" :busy="actions.busy.value" @clear="selection.clear()">
        <Button variant="ghost" :disabled="actions.busy.value" @click="removeSelected">
          <UndoIcon />
          移出清单
        </Button>
        <Button
          v-if="!allSelected"
          variant="ghost"
          class="text-muted-foreground"
          @click="selection.selectAll(items.map((f) => f.mid))"
        >
          <ListChecksIcon />
          全选
        </Button>
      </SelectionBar>
    </div>

    <FollowerDrawer v-model:follower="drawer" />
  </div>
</template>
