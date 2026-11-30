<script setup lang="ts">
import { LayersIcon, SettingsIcon, UserMinusIcon } from '@lucide/vue'
import { computed } from 'vue'
import { RouterLink, RouterView, useRoute } from 'vue-router'

import UserAvatar from '@/components/UserAvatar.vue'
import { useMe } from '@/composables/useMe'
import { cn } from '@/lib/utils'

const { data: me } = useMe()
const route = useRoute()
// 整理页自己管理滚动区域和内边距
const fullBleed = computed(() => route.meta.fullBleed === true)

const nav = [
  { to: '/', label: '整理', icon: LayersIcon },
  { to: '/pending', label: '待取关', icon: UserMinusIcon },
  { to: '/settings', label: '设置', icon: SettingsIcon },
]
</script>

<template>
  <div class="flex min-h-0 flex-1">
    <aside
      class="flex h-full w-[76px] shrink-0 flex-col items-center gap-2 border-r bg-sidebar py-4"
    >
      <div
        class="mb-3 flex size-10 items-center justify-center rounded-2xl bg-primary text-base font-bold text-primary-foreground shadow-sm"
        aria-hidden="true"
      >
        bf
      </div>
      <nav class="flex flex-1 flex-col items-center gap-1">
        <RouterLink
          v-for="item in nav"
          :key="item.to"
          :to="item.to"
          custom
          v-slot="{ href, navigate, isExactActive }"
        >
          <a
            :href="href"
            :class="
              cn(
                'flex w-14 flex-col items-center gap-1 rounded-xl py-2 text-[11px] font-medium text-muted-foreground transition-colors hover:bg-muted hover:text-foreground',
                isExactActive && 'bg-sidebar-accent text-sidebar-accent-foreground hover:bg-sidebar-accent',
              )
            "
            @click="navigate"
          >
            <component :is="item.icon" class="size-5" />
            {{ item.label }}
          </a>
        </RouterLink>
      </nav>
      <RouterLink to="/settings" :title="me?.uname">
        <UserAvatar :face="me?.face" :name="me?.uname" />
      </RouterLink>
    </aside>
    <main :class="cn('min-w-0 flex-1', fullBleed ? 'overflow-hidden' : 'overflow-y-auto p-8')">
      <RouterView />
    </main>
  </div>
</template>
