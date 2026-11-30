<script setup lang="ts">
import { GaugeIcon, MoonStarIcon } from '@lucide/vue'
import { useMutation } from '@tanstack/vue-query'
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { toast } from 'vue-sonner'

import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { useAppSettings } from '@/composables/useAppSettings'
import { useLiveState } from '@/composables/useLiveState'
import { averagePaceSeconds, durationEstimateText } from '@/lib/format'
import { JOB_TYPE_LABEL } from '@/lib/jobs'
import type { Job, JobPace } from '@/lib/types'
import { cn } from '@/lib/utils'

// 通用的「开始后台任务」确认框：说明、节奏选择与耗时估算。请求由调用方通过 run 传入。
const props = withDefaults(
  defineProps<{
    title: string
    /** 要处理的人数；未知时为 null，不显示估算。 */
    count: number | null
    run: (pace: JobPace) => Promise<Job>
    confirmText?: string
    /** 会修改 B 站账号的任务用醒目的确认按钮。 */
    danger?: boolean
  }>(),
  { confirmText: '开始', danger: false },
)
const emit = defineEmits<{ started: [job: Job] }>()
const open = defineModel<boolean>('open', { required: true })

const router = useRouter()
const live = useLiveState()
const settings = useAppSettings()

const pace = ref<JobPace>('NORMAL')
const serverError = ref('')

// 每次打开都从正常节奏开始，清掉上次的错误
watch(open, (value) => {
  if (!value) return
  pace.value = 'NORMAL'
  serverError.value = ''
})

const range = computed(() => {
  const s = settings.data.value
  return {
    NORMAL: s ? `${s.normalPaceMinSeconds}–${s.normalPaceMaxSeconds}` : '3–8',
    NIGHT: s ? `${s.nightPaceMinSeconds}–${s.nightPaceMaxSeconds}` : '30–90',
  }
})

function estimate(p: JobPace): string {
  if (props.count === null) return ''
  return durationEstimateText(props.count, averagePaceSeconds(p, settings.data.value))
}

const paces = computed(() => [
  {
    value: 'NORMAL' as const,
    label: '正常节奏',
    hint: `每次请求间隔 ${range.value.NORMAL} 秒`,
    icon: GaugeIcon,
    estimate: estimate('NORMAL'),
  },
  {
    value: 'NIGHT' as const,
    label: '夜间慢速',
    hint: `间隔 ${range.value.NIGHT} 秒，更不容易触发风控，适合挂一整晚`,
    icon: MoonStarIcon,
    estimate: estimate('NIGHT'),
  },
])

const start = useMutation({
  mutationFn: (p: JobPace) => props.run(p),
  onSuccess: (job) => {
    live.applyJob(job)
    open.value = false
    emit('started', job)
    toast.success(`「${JOB_TYPE_LABEL[job.type]}」已开始`, {
      description: '在后台慢慢执行，关闭页面也不会中断。',
      action: { label: '查看进度', onClick: () => void router.push('/tasks') },
    })
  },
  onError: (error) => {
    serverError.value = error.message
  },
})

function onOpenChange(value: boolean): void {
  if (!value && start.isPending.value) return
  open.value = value
}
</script>

<template>
  <Dialog :open="open" @update:open="onOpenChange">
    <DialogContent class="gap-5 sm:max-w-md">
      <DialogHeader>
        <DialogTitle class="text-base">{{ title }}</DialogTitle>
        <DialogDescription class="leading-6">
          <slot />
        </DialogDescription>
      </DialogHeader>

      <div class="grid gap-2" role="radiogroup" aria-label="执行节奏">
        <button
          v-for="p in paces"
          :key="p.value"
          type="button"
          role="radio"
          :aria-checked="pace === p.value"
          :class="
            cn(
              'flex items-start gap-3 rounded-xl border bg-background px-3.5 py-3 text-left outline-none transition-colors hover:bg-muted focus-visible:ring-3 focus-visible:ring-ring/40 dark:bg-input/20',
              pace === p.value && 'border-primary bg-accent/60 hover:bg-accent/60 dark:bg-accent/50',
            )
          "
          @click="pace = p.value"
        >
          <span
            :class="
              cn(
                'mt-0.5 flex size-8 shrink-0 items-center justify-center rounded-lg bg-muted text-muted-foreground',
                pace === p.value && 'bg-primary text-primary-foreground',
              )
            "
          >
            <component :is="p.icon" class="size-4" />
          </span>
          <span class="flex min-w-0 flex-1 flex-col gap-0.5">
            <span class="flex items-baseline justify-between gap-2">
              <span class="text-sm font-medium">{{ p.label }}</span>
              <span v-if="p.estimate" class="text-xs text-muted-foreground tabular-nums">{{ p.estimate }}</span>
            </span>
            <span class="text-xs leading-5 text-muted-foreground">{{ p.hint }}</span>
          </span>
        </button>
      </div>

      <p v-if="serverError" role="alert" class="-mt-1 rounded-lg bg-destructive/10 px-3 py-2 text-[13px] text-destructive">
        {{ serverError }}
      </p>

      <DialogFooter>
        <Button variant="outline" :disabled="start.isPending.value" @click="open = false">取消</Button>
        <Button
          :variant="danger ? 'destructive' : 'default'"
          :class="danger && 'bg-destructive text-white hover:bg-destructive/90 dark:bg-destructive dark:hover:bg-destructive/90'"
          :disabled="start.isPending.value"
          :aria-busy="start.isPending.value"
          @click="start.mutate(pace)"
        >
          {{ start.isPending.value ? '正在创建…' : confirmText }}
        </Button>
      </DialogFooter>
    </DialogContent>
  </Dialog>
</template>
