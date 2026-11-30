<script setup lang="ts">
import { computed } from 'vue'

import { Avatar, AvatarFallback, AvatarImage } from '@/components/ui/avatar'
import { httpsUrl } from '@/lib/api'

const props = defineProps<{ face?: string; name?: string }>()

const src = computed(() => httpsUrl(props.face))
const initial = computed(() => (props.name ?? '?').slice(0, 1))
</script>

<template>
  <Avatar>
    <AvatarImage :src="src" :alt="name" referrerpolicy="no-referrer" />
    <AvatarFallback class="bg-accent text-accent-foreground">{{ initial }}</AvatarFallback>
  </Avatar>
</template>
