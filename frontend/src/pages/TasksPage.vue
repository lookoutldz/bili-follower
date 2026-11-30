<script setup lang="ts">
import { useMutation } from '@tanstack/vue-query'
import { ListTodoIcon } from '@lucide/vue'
import { computed } from 'vue'
import { toast } from 'vue-sonner'

import JobCard from '@/components/JobCard.vue'
import { useLiveState } from '@/composables/useLiveState'
import { useNow } from '@/composables/useNow'
import { api } from '@/lib/api'
import { isFinished } from '@/lib/jobs'
import type { Job } from '@/lib/types'

const live = useLiveState()
const now = useNow()

const all = computed(() => [...live.jobs.value.values()].sort((a, b) => b.id - a.id))
const current = computed(() => all.value.filter((j) => !isFinished(j)).reverse())
const history = computed(() => all.value.filter(isFinished).slice(0, 50))

type JobAction = 'pause' | 'resume' | 'cancel'

const act = useMutation({
  mutationFn: ({ id, action }: { id: number; action: JobAction }) =>
    api<Job>(`/api/jobs/${id}:${action}`, { method: 'POST' }),
  onSuccess: (job) => live.applyJob(job),
  onError: (error) => toast.error(error.message),
})
</script>

<template>
  <div class="mx-auto flex min-h-full max-w-3xl flex-col">
    <header class="pb-6">
      <h1 class="text-[22px] leading-7 font-semibold tracking-tight">任务</h1>
      <p class="mt-1 max-w-xl text-sm text-muted-foreground">
        同步、补全与取关都在后台慢速执行，遇到风控会自动冷却。关闭页面不会中断任务。
      </p>
    </header>

    <section v-if="current.length > 0" class="flex flex-col gap-3" aria-label="进行中的任务">
      <JobCard
        v-for="job in current"
        :key="job.id"
        :job="job"
        :now="now"
        :busy="act.isPending.value"
        :gate-stopped="live.gate.value?.mode === 'STOPPED'"
        @pause="act.mutate({ id: job.id, action: 'pause' })"
        @resume="act.mutate({ id: job.id, action: 'resume' })"
        @cancel="act.mutate({ id: job.id, action: 'cancel' })"
      />
    </section>

    <div
      v-else-if="live.loaded.value && history.length === 0"
      class="mx-auto mt-20 flex max-w-sm flex-col items-center gap-3 text-center"
    >
      <div class="flex size-12 items-center justify-center rounded-2xl bg-accent text-primary">
        <ListTodoIcon class="size-6" />
      </div>
      <div class="text-base font-medium">还没有任务</div>
      <p class="text-sm text-muted-foreground">在整理页点「同步」或在待取关页执行取关后，进度会出现在这里。</p>
    </div>
    <div v-else-if="current.length === 0 && history.length > 0" class="rounded-2xl bg-muted/50 px-5 py-4 text-sm text-muted-foreground">
      当前没有进行中的任务。
    </div>

    <section v-if="history.length > 0" class="mt-8" aria-label="历史任务">
      <h2 class="mb-3 text-sm font-medium text-muted-foreground">最近任务</h2>
      <div class="flex flex-col gap-2.5">
        <JobCard v-for="job in history" :key="job.id" :job="job" :now="now" />
      </div>
    </section>
  </div>
</template>
