<script setup lang="ts">
import { computed } from 'vue'

import type { Follower } from '@/lib/types'

const props = defineProps<{ follower: Follower }>()

// 标记按重要程度排列：账号状态 > 关系 > 身份。
const badges = computed(() => {
  const f = props.follower
  const list: { label: string; class: string; title?: string }[] = []
  if (f.isDeactivated)
    list.push({ label: '已注销', class: 'bg-destructive/10 text-destructive' })
  if (f.isPending)
    list.push({ label: '待取关', class: 'bg-muted text-muted-foreground ring-1 ring-inset ring-border' })
  if (f.isSpecial)
    list.push({
      label: '特别关注',
      class: 'bg-amber-500/12 text-amber-700 dark:bg-amber-400/15 dark:text-amber-300',
    })
  if (f.isMutual) list.push({ label: '互关', class: 'bg-accent text-accent-foreground' })
  if (f.officialDesc)
    list.push({
      label: '认证',
      class: 'bg-sky-500/10 text-sky-700 dark:bg-sky-400/15 dark:text-sky-300',
      title: f.officialDesc,
    })
  return list
})
</script>

<template>
  <ul v-if="badges.length" class="flex flex-wrap gap-1" aria-label="标记">
    <li
      v-for="badge in badges"
      :key="badge.label"
      :title="badge.title"
      :class="['rounded-full px-1.5 py-px text-[11px] leading-4 font-medium', badge.class]"
    >
      {{ badge.label }}
    </li>
  </ul>
</template>
