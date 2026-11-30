<script setup lang="ts">
import { ClockIcon, PauseIcon, PlayIcon, XIcon } from '@lucide/vue'
import { computed, ref } from 'vue'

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
import { formatClock, secondsUntil } from '@/composables/useNow'
import { formatDate } from '@/lib/format'
import { JOB_PACE_LABEL, JOB_STATUS_LABEL, JOB_TYPE_LABEL, isFinished, progressPercent } from '@/lib/jobs'
import type { Job } from '@/lib/types'
import { cn } from '@/lib/utils'

const props = defineProps<{ job: Job; now: number; busy?: boolean; gateStopped?: boolean }>()
const emit = defineEmits<{ pause: []; resume: []; cancel: [] }>()

const confirmCancel = ref(false)

const finished = computed(() => isFinished(props.job))
const percent = computed(() => progressPercent(props.job))
const cooldown = computed(() =>
  props.job.status === 'COOLDOWN' ? secondsUntil(props.job.cooldownUntil, props.now) : 0,
)
const canPause = computed(() => ['QUEUED', 'RUNNING', 'COOLDOWN'].includes(props.job.status))
const canResume = computed(() => props.job.status === 'PAUSED' || props.job.status === 'STOPPED_RISK')
// 风控停止的任务要先恢复网关，再继续任务
const resumeBlocked = computed(() => props.job.status === 'STOPPED_RISK' && props.gateStopped === true)

const tone = computed(() => {
  switch (props.job.status) {
    case 'RUNNING':
      return 'bg-accent text-accent-foreground'
    case 'COOLDOWN':
    case 'STOPPED_RISK':
    case 'FAILED':
      return 'bg-destructive/10 text-destructive'
    case 'DONE':
      return 'bg-chart-4/15 text-chart-4'
    default:
      return 'bg-muted text-muted-foreground'
  }
})

const when = computed(() => formatDate(props.job.finishedAt ?? props.job.startedAt ?? props.job.createdAt))

function confirm(): void {
  confirmCancel.value = false
  emit('cancel')
}
</script>

<template>
  <article
    :class="
      cn(
        'rounded-2xl bg-card p-5 ring-1 ring-foreground/10',
        !finished && 'shadow-sm',
        finished && 'p-4',
      )
    "
  >
    <div class="flex flex-wrap items-center gap-x-3 gap-y-2">
      <h3 class="text-[15px] font-semibold tracking-tight">{{ JOB_TYPE_LABEL[job.type] }}</h3>
      <span :class="cn('rounded-full px-2.5 py-0.5 text-xs font-medium', tone)">
        {{ JOB_STATUS_LABEL[job.status] }}
      </span>
      <span v-if="!finished" class="text-xs text-muted-foreground">{{ JOB_PACE_LABEL[job.pace] }}</span>
      <span v-else class="text-xs text-muted-foreground tabular-nums">{{ when }}</span>

      <div v-if="!finished" class="ml-auto flex items-center gap-2">
        <Button v-if="canPause" variant="outline" size="sm" :disabled="busy" @click="emit('pause')">
          <PauseIcon />
          暂停
        </Button>
        <Button v-if="canResume" size="sm" :disabled="busy || resumeBlocked" @click="emit('resume')">
          <PlayIcon />
          继续
        </Button>
        <Button variant="ghost" size="sm" :disabled="busy" @click="confirmCancel = true">
          <XIcon />
          取消
        </Button>
      </div>
    </div>

    <div class="mt-3.5">
      <div v-if="percent !== null" class="flex items-center gap-3">
        <div
          class="h-2 flex-1 overflow-hidden rounded-full bg-muted"
          role="progressbar"
          :aria-valuenow="percent"
          aria-valuemin="0"
          aria-valuemax="100"
        >
          <div
            :class="cn('h-full rounded-full bg-primary transition-[width] duration-500', job.status === 'DONE' && 'bg-chart-4')"
            :style="{ width: `${percent}%` }"
          />
        </div>
        <span class="text-sm text-muted-foreground tabular-nums">{{ job.done }}/{{ job.total }}</span>
      </div>
      <div v-else class="text-sm text-muted-foreground tabular-nums">已处理 {{ job.done }} 项</div>
    </div>

    <div class="mt-2.5 flex flex-wrap items-center gap-x-4 gap-y-1 text-[13px]">
      <span v-if="job.failed > 0" class="text-destructive tabular-nums">失败 {{ job.failed }} 项</span>
      <span v-if="job.status === 'COOLDOWN'" class="inline-flex items-center gap-1 text-primary tabular-nums">
        <ClockIcon class="size-3.5" />
        冷却倒计时 {{ formatClock(cooldown) }}
      </span>
      <span v-if="job.status === 'STOPPED_RISK' && resumeBlocked" class="text-muted-foreground">
        请先在顶部风控提示中点「恢复」，再点「继续」
      </span>
      <span v-if="job.message" class="min-w-0 text-muted-foreground">{{ job.message }}</span>
    </div>

    <AlertDialog v-model:open="confirmCancel">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>取消「{{ JOB_TYPE_LABEL[job.type] }}」？</AlertDialogTitle>
          <AlertDialogDescription>已处理的部分不会回退，取消后任务不能再继续。</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel>再想想</AlertDialogCancel>
          <Button variant="destructive" @click="confirm">取消任务</Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </article>
</template>
