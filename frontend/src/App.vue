<script setup lang="ts">
import { RouterView } from 'vue-router'

import RiskBanner from '@/components/RiskBanner.vue'
import { Toaster } from '@/components/ui/sonner'
</script>

<template>
  <div class="flex h-dvh flex-col">
    <RiskBanner />
    <div class="flex min-h-0 flex-1 flex-col overflow-y-auto">
      <RouterView />
    </div>
  </div>
  <Toaster position="top-center" rich-colors />
</template>
