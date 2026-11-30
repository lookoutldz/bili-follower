<script setup lang="ts">
import { AlertCircleIcon, RotateCwIcon } from '@lucide/vue'
import { useVirtualizer } from '@tanstack/vue-virtual'
import { useResizeObserver } from '@vueuse/core'
import { computed, ref, watch } from 'vue'

import FollowerCard from '@/components/FollowerCard.vue'
import FollowerCardSkeleton from '@/components/FollowerCardSkeleton.vue'
import { Button } from '@/components/ui/button'
import { CARD_GAP, CARD_HEIGHT, CARD_MIN_WIDTH } from '@/lib/layout'
import type { Follower } from '@/lib/types'

const props = defineProps<{
  items: Follower[]
  selected: Set<number>
  loading: boolean
  error: Error | null
  hasMore: boolean
  loadingMore: boolean
  /** 加载下一页失败：底部显示重试行，不再自动加载。 */
  loadMoreFailed?: boolean
}>()

const emit = defineEmits<{
  loadMore: []
  retry: []
  toggle: [mid: number, event: MouseEvent]
  open: [follower: Follower]
  cardDragstart: [follower: Follower, event: DragEvent]
  cardDragend: []
}>()

const scroller = ref<HTMLElement | null>(null)
const width = ref(0)
useResizeObserver(scroller, (entries) => {
  width.value = entries[0]?.contentRect.width ?? 0
})

const columns = computed(() =>
  Math.max(1, Math.floor((width.value + CARD_GAP) / (CARD_MIN_WIDTH + CARD_GAP))),
)
const rowCount = computed(() => Math.ceil(props.items.length / columns.value))
const selecting = computed(() => props.selected.size > 0)

const virtualizer = useVirtualizer(
  computed(() => ({
    // 还有下一页时多留一行放骨架卡片
    count: rowCount.value + (props.hasMore ? 1 : 0),
    getScrollElement: () => scroller.value,
    estimateSize: () => CARD_HEIGHT + CARD_GAP,
    overscan: 2,
  })),
)

const rows = computed(() =>
  virtualizer.value.getVirtualItems().map((row) => ({
    key: String(row.key),
    start: row.start,
    index: row.index,
    items: props.items.slice(row.index * columns.value, (row.index + 1) * columns.value),
  })),
)

// 滚动接近底部时加载下一页
watch(
  () => [rows.value.at(-1)?.index ?? -1, rowCount.value, props.hasMore, props.loadingMore, props.loadMoreFailed] as const,
  ([last, count, hasMore, loadingMore, failed]) => {
    if (hasMore && !loadingMore && !failed && last >= count - 2) emit('loadMore')
  },
)

const gridStyle = computed(() => ({
  gridTemplateColumns: `repeat(${columns.value}, minmax(0, 1fr))`,
  gap: `${CARD_GAP}px`,
}))
</script>

<template>
  <div ref="scroller" class="h-full overflow-y-auto px-6 pt-1 pb-32 [scrollbar-gutter:stable]">
    <div v-if="loading" :style="gridStyle" class="grid" aria-busy="true" aria-label="加载中">
      <FollowerCardSkeleton v-for="i in columns * 2" :key="i" />
    </div>

    <div
      v-else-if="error"
      role="alert"
      class="mx-auto mt-24 flex max-w-sm flex-col items-center gap-3 text-center"
    >
      <div class="flex size-12 items-center justify-center rounded-2xl bg-destructive/10 text-destructive">
        <AlertCircleIcon class="size-6" />
      </div>
      <div class="text-base font-medium">关注列表没有加载出来</div>
      <p class="text-sm text-muted-foreground">{{ error.message }}</p>
      <Button variant="outline" class="mt-1" @click="emit('retry')">
        <RotateCwIcon />
        重试
      </Button>
    </div>

    <div v-else-if="items.length === 0" class="mx-auto mt-24 flex max-w-sm flex-col items-center gap-3 text-center">
      <slot name="empty" />
    </div>

    <div v-else class="relative w-full" :style="{ height: `${virtualizer.getTotalSize()}px` }">
      <div
        v-for="row in rows"
        :key="row.key"
        class="absolute inset-x-0 top-0 grid"
        :style="{ ...gridStyle, transform: `translateY(${row.start}px)` }"
      >
        <template v-if="row.items.length">
          <FollowerCard
            v-for="follower in row.items"
            :key="follower.mid"
            :follower="follower"
            :selected="selected.has(follower.mid)"
            :selecting="selecting"
            draggable
            @toggle="emit('toggle', follower.mid, $event)"
            @open="emit('open', follower)"
            @dragstart="emit('cardDragstart', follower, $event)"
            @dragend="emit('cardDragend')"
          />
        </template>
        <div
          v-else-if="loadMoreFailed && !loadingMore"
          role="alert"
          class="col-span-full flex h-24 items-center justify-center gap-3 rounded-2xl border border-dashed text-sm text-muted-foreground"
        >
          <AlertCircleIcon class="size-4 text-destructive" />
          加载失败，
          <Button variant="outline" size="sm" @click="emit('loadMore')">
            <RotateCwIcon />
            重试
          </Button>
        </div>
        <template v-else>
          <FollowerCardSkeleton v-for="i in columns" :key="i" />
        </template>
      </div>
    </div>
  </div>
</template>
