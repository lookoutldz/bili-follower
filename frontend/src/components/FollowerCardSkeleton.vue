<script setup lang="ts">
import { Skeleton } from '@/components/ui/skeleton'
import { CARD_HEIGHT } from '@/lib/layout'
</script>

<template>
  <div
    aria-hidden="true"
    class="flex flex-col rounded-2xl border bg-card p-4"
    :style="{ height: `${CARD_HEIGHT}px` }"
  >
    <div class="flex items-center gap-3">
      <Skeleton class="size-11 rounded-full" />
      <div class="flex flex-1 flex-col gap-2">
        <Skeleton class="h-4 w-2/3" />
        <Skeleton class="h-3 w-1/3" />
      </div>
    </div>
    <Skeleton class="mt-4 h-3 w-full" />
    <Skeleton class="mt-2 h-3 w-4/5" />
    <div class="mt-4 flex flex-1 flex-col gap-2">
      <div v-for="i in 3" :key="i" class="flex items-center gap-2.5">
        <Skeleton class="h-10 w-[72px] rounded-lg" />
        <Skeleton class="h-3 flex-1" />
      </div>
    </div>
    <Skeleton class="mt-3 h-3 w-1/2" />
  </div>
</template>
