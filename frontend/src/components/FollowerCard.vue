<script setup lang="ts">
import { CheckIcon, FilmIcon } from '@lucide/vue'
import { computed } from 'vue'

import FollowerBadges from '@/components/FollowerBadges.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { coverThumb, EMPTY_SIGN, formatDate, lastUpdateText } from '@/lib/format'
import { CARD_HEIGHT } from '@/lib/layout'
import type { Follower } from '@/lib/types'
import { cn } from '@/lib/utils'

const props = defineProps<{
  follower: Follower
  selected: boolean
  /** 有任意卡片被选中时，勾选框常驻显示。 */
  selecting: boolean
  draggable?: boolean
}>()

const emit = defineEmits<{
  toggle: [event: MouseEvent]
  open: []
  dragstart: [event: DragEvent]
  dragend: []
}>()

const videos = computed(() => props.follower.recentVideos.slice(0, 3))
const sign = computed(() => props.follower.sign.trim())
const followedOn = computed(() => formatDate(props.follower.followedAt))
const lastUpdate = computed(() => lastUpdateText(props.follower.lastUploadAt, props.follower.quietSince))
const activityKnown = computed(() => !!props.follower.lastUploadAt || !!props.follower.quietSince)

function onKeydown(event: KeyboardEvent): void {
  if (event.target !== event.currentTarget) return
  if (event.key === 'Enter') emit('open')
  if (event.key === ' ') {
    event.preventDefault()
    emit('toggle', new MouseEvent('click', { shiftKey: event.shiftKey }))
  }
}
</script>

<template>
  <article
    tabindex="0"
    :aria-label="follower.uname"
    :aria-selected="selected"
    :draggable="draggable"
    :style="{ height: `${CARD_HEIGHT}px` }"
    :class="
      cn(
        'group/card relative flex cursor-pointer flex-col rounded-2xl border bg-card p-4 text-card-foreground outline-none transition-[border-color,box-shadow,background-color] duration-150',
        'hover:border-primary/30 hover:shadow-[0_6px_24px_-12px_rgb(251_114_153/0.45)] focus-visible:ring-3 focus-visible:ring-ring/40',
        selected && 'border-primary/60 bg-accent/40 shadow-[0_0_0_1px_var(--primary)] hover:border-primary/60',
        follower.isDeactivated && !selected && 'bg-muted/40',
      )
    "
    @click="emit('open')"
    @keydown="onKeydown"
    @dragstart="emit('dragstart', $event)"
    @dragend="emit('dragend')"
  >
    <button
      type="button"
      role="checkbox"
      :aria-checked="selected"
      :aria-label="`选择 ${follower.uname}`"
      :class="
        cn(
          'absolute top-3 right-3 flex size-5 items-center justify-center rounded-md border-[1.5px] border-input bg-card text-primary-foreground outline-none transition-all duration-150',
          'focus-visible:ring-3 focus-visible:ring-ring/50 hover:border-primary',
          selecting || selected ? 'opacity-100' : 'opacity-0 group-hover/card:opacity-100 group-focus-within/card:opacity-100',
          selected && 'border-primary bg-primary',
        )
      "
      @click.stop="emit('toggle', $event)"
    >
      <CheckIcon v-if="selected" class="size-3.5" :stroke-width="3" />
    </button>

    <header class="flex items-start gap-3 pr-6">
      <UserAvatar
        :face="follower.face"
        :name="follower.uname"
        :seed="follower.mid"
        :class="cn('size-11 shrink-0 ring-2 ring-background', follower.isDeactivated && 'grayscale')"
      />
      <div class="min-w-0 flex-1 pt-0.5">
        <h3
          :class="
            cn(
              'truncate text-[15px] leading-5 font-semibold tracking-tight',
              follower.isDeactivated && 'text-muted-foreground line-through decoration-1',
            )
          "
          :title="follower.uname"
        >
          {{ follower.uname }}
        </h3>
        <FollowerBadges :follower="follower" class="mt-1" />
      </div>
    </header>

    <p
      :class="
        cn(
          'mt-3 line-clamp-2 h-10 text-[13px] leading-5 break-all',
          sign ? 'text-foreground/75' : 'text-muted-foreground italic',
        )
      "
      :title="sign || undefined"
    >
      {{ sign || EMPTY_SIGN }}
    </p>

    <ul v-if="videos.length" class="mt-3 flex min-h-0 flex-1 flex-col gap-2 overflow-hidden" aria-label="最近投稿">
      <li v-for="video in videos" :key="video.bvid" class="flex h-10 shrink-0 items-center gap-2.5">
        <img
          :src="coverThumb(video.cover, 144, 80)"
          alt=""
          referrerpolicy="no-referrer"
          loading="lazy"
          class="h-10 w-[72px] shrink-0 rounded-lg bg-muted object-cover"
        />
        <span class="line-clamp-2 text-xs leading-[18px] text-foreground/80" :title="video.title">
          {{ video.title }}
        </span>
      </li>
    </ul>
    <div
      v-else
      class="mt-3 flex flex-1 flex-col items-center justify-center gap-1.5 rounded-xl border border-dashed text-xs text-muted-foreground"
    >
      <FilmIcon class="size-4 opacity-60" />
      还没有同步到投稿
    </div>

    <footer
      class="mt-3 flex items-center justify-between gap-1 border-t pt-3 text-[11px] leading-4 whitespace-nowrap text-muted-foreground tabular-nums"
    >
      <span class="truncate">{{ followedOn ? `关注于 ${followedOn}` : '关注时间未知' }}</span>
      <span :class="['shrink-0', !activityKnown && 'opacity-70']">{{ lastUpdate }}</span>
    </footer>
  </article>
</template>
