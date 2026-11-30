<script setup lang="ts">
import { ListChecksIcon, LoaderCircleIcon, RotateCwIcon, UndoIcon, UserMinusIcon } from '@lucide/vue'
import { useQuery } from '@tanstack/vue-query'
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'

import FollowerCard from '@/components/FollowerCard.vue'
import FollowerCardSkeleton from '@/components/FollowerCardSkeleton.vue'
import FollowerDrawer from '@/components/FollowerDrawer.vue'
import SelectionBar from '@/components/SelectionBar.vue'
import StartJobDialog from '@/components/StartJobDialog.vue'
import { Button, buttonVariants } from '@/components/ui/button'
import { useAppSettings } from '@/composables/useAppSettings'
import { useLiveState } from '@/composables/useLiveState'
import { useMemberActions } from '@/composables/useMemberActions'
import { useSelection } from '@/composables/useSelection'
import { api } from '@/lib/api'
import { CARD_GAP, CARD_MIN_WIDTH } from '@/lib/layout'
import type { Follower, Job, JobPace } from '@/lib/types'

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

// ---- 执行取关（后台任务）----
const live = useLiveState()
const settings = useAppSettings()
const confirming = ref(false)

const unfollowing = computed(() => live.unfinishedTypes.value.has('UNFOLLOW'))
const cap = computed(() => settings.data.value?.relationWriteCap ?? null)

// 确认框打开时看到的清单就是要处理的人：按加入时间从早到晚（列表是从新到旧显示的），
// 后端同样只保留仍在清单里的人、按加入时间先后取前 cap 人。一次请求最多 MAX_MIDS 个。
const MAX_MIDS = 500
const confirmedMids = ref<number[]>([])
const listedCount = ref(0)
const unfollowCount = computed(() =>
  cap.value === null ? confirmedMids.value.length : Math.min(confirmedMids.value.length, cap.value),
)
const capped = computed(() => cap.value !== null && listedCount.value > cap.value)

function openConfirm(): void {
  listedCount.value = items.value.length
  confirmedMids.value = items.value
    .map((f) => f.mid)
    .reverse()
    .slice(0, MAX_MIDS)
  confirming.value = true
}

function execute(pace: JobPace): Promise<Job> {
  return api<Job>('/api/pending-unfollows:execute', { method: 'POST', body: { pace, mids: confirmedMids.value } })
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
          准备取关的人先放在这里。点「执行取关」之前，清单只保存在本地，不会改动 B 站上的关注。
        </p>
      </div>
      <RouterLink
        v-if="unfollowing"
        to="/tasks"
        :class="buttonVariants({ variant: 'outline', size: 'lg' }) + ' ml-auto rounded-xl bg-card px-3.5 shadow-xs'"
        title="查看取关任务的进度"
      >
        <LoaderCircleIcon class="animate-spin text-primary" />
        取关进行中…
      </RouterLink>
      <Button
        v-else
        size="lg"
        class="ml-auto rounded-xl px-3.5"
        :disabled="items.length === 0 || settings.isLoading.value"
        @click="openConfirm"
      >
        <UserMinusIcon />
        执行取关
      </Button>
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

    <StartJobDialog
      v-model:open="confirming"
      title="执行取关"
      :count="unfollowCount"
      :run="execute"
      confirm-text="开始取关"
      danger
    >
      将取关 <strong class="font-semibold text-foreground tabular-nums">{{ unfollowCount }}</strong> 人<template
        v-if="capped"
        >（清单共 <span class="tabular-nums">{{ listedCount }}</span> 人，本次上限
        <span class="tabular-nums">{{ cap }}</span> 人，将按加入时间先后处理前
        <span class="tabular-nums">{{ cap }}</span> 人）</template
      >，此操作会立即修改你的 B 站账号，且无法撤销。
    </StartJobDialog>
  </div>
</template>
