<script setup lang="ts">
import { LoaderCircleIcon, XIcon } from '@lucide/vue'

// 底部浮动操作栏：有选中时滑入。具体操作由使用方通过默认插槽提供。
defineProps<{ count: number; busy?: boolean }>()
const emit = defineEmits<{ clear: [] }>()
</script>

<template>
  <Transition
    enter-active-class="transition duration-200 ease-out"
    enter-from-class="translate-y-4 opacity-0"
    leave-active-class="transition duration-150 ease-in"
    leave-to-class="translate-y-4 opacity-0"
  >
    <div
      v-if="count > 0"
      role="toolbar"
      aria-label="已选操作"
      class="pointer-events-auto flex max-w-full items-center gap-1 overflow-x-auto rounded-2xl border bg-popover/95 p-1.5 pl-4 text-sm text-popover-foreground shadow-[0_12px_40px_-12px_rgb(0_0_0/0.25)] backdrop-blur-md dark:shadow-[0_12px_40px_-12px_rgb(0_0_0/0.7)]"
    >
      <span class="mr-2 flex items-center gap-2 font-medium whitespace-nowrap tabular-nums">
        <LoaderCircleIcon v-if="busy" class="size-4 animate-spin text-primary" />
        已选 <span class="text-primary">{{ count }}</span> 人
      </span>
      <span class="mx-1 h-5 w-px bg-border" aria-hidden="true" />
      <slot />
      <span class="mx-1 h-5 w-px bg-border" aria-hidden="true" />
      <button
        type="button"
        class="flex h-8 items-center gap-1 rounded-lg px-2.5 whitespace-nowrap text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
        @click="emit('clear')"
      >
        <XIcon class="size-4" />
        取消选择
      </button>
    </div>
  </Transition>
</template>
