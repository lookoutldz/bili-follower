<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ShieldAlertIcon, XIcon } from '@lucide/vue'

import { onRiskError, type ApiError } from '@/lib/api'

// 风控提示：只在本组件内保存状态，通过 api 层的订阅接收错误。
const message = ref('')
const stopped = ref(false)
const deadline = ref<number | null>(null)
const now = ref(Date.now())
const visible = ref(false)

let timer: number | undefined
let unsubscribe: (() => void) | undefined

const remaining = computed(() =>
  deadline.value === null ? 0 : Math.max(0, Math.ceil((deadline.value - now.value) / 1000)),
)

const text = computed(() => {
  if (stopped.value) return '已因风控停止：请等待数小时后重启应用再试'
  if (remaining.value > 0) return `${message.value}，${formatDuration(remaining.value)}后可重试`
  return message.value
})

function formatDuration(seconds: number): string {
  if (seconds < 60) return `${seconds} 秒`
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  return s === 0 ? `${m} 分钟` : `${m} 分 ${s} 秒`
}

function handle(error: ApiError): void {
  message.value = error.message || '触发了 B 站风控'
  // RISK_COOLDOWN 没有冷却时间说明网关已停止；RISK_CONTROL 在网关停止时由后端给出同样的停止文案
  stopped.value = error.code === 'RISK_COOLDOWN' && error.retryAfterSeconds === undefined
  deadline.value =
    error.retryAfterSeconds === undefined ? null : Date.now() + error.retryAfterSeconds * 1000
  now.value = Date.now()
  visible.value = true
}

onMounted(() => {
  unsubscribe = onRiskError(handle)
  timer = window.setInterval(() => {
    now.value = Date.now()
    // 倒计时结束后自动收起
    if (visible.value && !stopped.value && deadline.value !== null && remaining.value === 0) {
      visible.value = false
    }
  }, 1000)
})

onBeforeUnmount(() => {
  unsubscribe?.()
  window.clearInterval(timer)
})
</script>

<template>
  <div
    v-if="visible"
    role="alert"
    class="flex items-center gap-3 bg-primary px-4 py-2.5 text-sm font-medium text-primary-foreground"
  >
    <ShieldAlertIcon class="size-4 shrink-0" />
    <span class="flex-1 tabular-nums">{{ text }}</span>
    <button
      type="button"
      class="rounded-md p-1 transition-colors hover:bg-white/20"
      aria-label="关闭提示"
      @click="visible = false"
    >
      <XIcon class="size-4" />
    </button>
  </div>
</template>
