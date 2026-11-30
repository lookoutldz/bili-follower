<script setup lang="ts">
import { computed } from 'vue'

import { Avatar, AvatarFallback, AvatarImage } from '@/components/ui/avatar'
import { httpsUrl } from '@/lib/api'
import { hasFace, hueOf, initialOf } from '@/lib/format'

// seed 存在时（通常是 mid），没有头像的人显示按 seed 固定配色的首字母色块。
const props = defineProps<{ face?: string; name?: string; seed?: number }>()

const src = computed(() => (hasFace(props.face) ? httpsUrl(props.face) : ''))
const initial = computed(() => initialOf(props.name))
const tint = computed(() =>
  props.seed === undefined ? undefined : { '--avatar-hue': String(hueOf(props.seed)) },
)
</script>

<template>
  <Avatar>
    <AvatarImage v-if="src" :src="src" :alt="name" referrerpolicy="no-referrer" loading="lazy" />
    <AvatarFallback
      :style="tint"
      :class="
        tint
          ? 'bg-[hsl(var(--avatar-hue)_85%_93%)] font-semibold text-[hsl(var(--avatar-hue)_55%_38%)] dark:bg-[hsl(var(--avatar-hue)_30%_22%)] dark:text-[hsl(var(--avatar-hue)_70%_75%)]'
          : 'bg-accent text-accent-foreground'
      "
    >
      {{ initial }}
    </AvatarFallback>
  </Avatar>
</template>
