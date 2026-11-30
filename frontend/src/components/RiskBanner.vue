<script setup lang="ts">
import { useMutation } from '@tanstack/vue-query'
import { PlayIcon, ShieldAlertIcon, XIcon } from '@lucide/vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { toast } from 'vue-sonner'

import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { useLiveState } from '@/composables/useLiveState'
import { formatClock, secondsUntil, useNow } from '@/composables/useNow'
import { api, onRiskError, type ApiError } from '@/lib/api'
import { formatDuration } from '@/lib/format'
import type { GateStatus } from '@/lib/types'

const live = useLiveState()
const now = useNow()

// 网关状态（事件流推送）是准的；API 返回的风控错误只用来立即提示，网关状态到达后由它接管
const gateMode = computed(() => live.gate.value?.mode ?? 'OPEN')
const cooldownLeft = computed(() => secondsUntil(live.gate.value?.cooldownUntil, now.value))

const apiMessage = ref('')
const apiDeadline = ref<number | null>(null)
const apiVisible = ref(false)

const apiRemaining = computed(() =>
  apiDeadline.value === null ? 0 : Math.max(0, Math.ceil((apiDeadline.value - now.value) / 1000)),
)
const apiText = computed(() =>
  apiRemaining.value > 0
    ? `${apiMessage.value}，${formatDuration(apiRemaining.value)}后可重试`
    : apiMessage.value,
)
// 倒计时结束后自动收起
const showApi = computed(
  () => apiVisible.value && (apiDeadline.value === null || apiRemaining.value > 0),
)

let unsubscribe: (() => void) | undefined
onMounted(() => {
  unsubscribe = onRiskError((error: ApiError) => {
    apiMessage.value = error.message || '触发了 B 站风控'
    apiDeadline.value =
      error.retryAfterSeconds === undefined ? null : Date.now() + error.retryAfterSeconds * 1000
    apiVisible.value = true
  })
})
onBeforeUnmount(() => unsubscribe?.())

const confirmOpen = ref(false)
const resume = useMutation({
  mutationFn: () => api<GateStatus>('/api/gate:resume', { method: 'POST' }),
  onSuccess: (gate) => {
    live.gate.value = gate
    confirmOpen.value = false
  },
  onError: (error) => {
    confirmOpen.value = false
    toast.error(error.message)
  },
})
</script>

<template>
  <div
    v-if="gateMode === 'COOLDOWN'"
    role="alert"
    class="flex items-center gap-3 bg-primary px-4 py-2.5 text-sm font-medium text-primary-foreground"
  >
    <ShieldAlertIcon class="size-4 shrink-0" />
    <span class="flex-1 tabular-nums">
      B 站风控冷却中，约 {{ formatClock(cooldownLeft) }} 后自动继续
    </span>
  </div>

  <div
    v-else-if="gateMode === 'STOPPED'"
    role="alert"
    class="flex items-center gap-3 bg-primary px-4 py-2 text-sm font-medium text-primary-foreground"
  >
    <ShieldAlertIcon class="size-4 shrink-0" />
    <span class="flex-1">已因风控停止</span>
    <Button
      size="sm"
      class="bg-white text-primary shadow-none hover:bg-white/90"
      :disabled="resume.isPending.value"
      @click="confirmOpen = true"
    >
      <PlayIcon />
      恢复
    </Button>
  </div>

  <div
    v-else-if="showApi"
    role="alert"
    class="flex items-center gap-3 bg-primary px-4 py-2.5 text-sm font-medium text-primary-foreground"
  >
    <ShieldAlertIcon class="size-4 shrink-0" />
    <span class="flex-1 tabular-nums">{{ apiText }}</span>
    <button
      type="button"
      class="rounded-md p-1 transition-colors hover:bg-white/20"
      aria-label="关闭提示"
      @click="apiVisible = false"
    >
      <XIcon class="size-4" />
    </button>
  </div>

  <AlertDialog v-model:open="confirmOpen">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>恢复 B 站请求？</AlertDialogTitle>
        <AlertDialogDescription>恢复后可以在任务页继续被停止的任务。建议等待数小时后再恢复。确定现在恢复吗？</AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel>再等等</AlertDialogCancel>
        <Button :disabled="resume.isPending.value" @click="resume.mutate()">
          {{ resume.isPending.value ? '恢复中…' : '确定恢复' }}
        </Button>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
