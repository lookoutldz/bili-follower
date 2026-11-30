import { computed, ref } from 'vue'

import { api } from '@/lib/api'
import { connectEvents } from '@/lib/events'
import { isEarlierInstant } from '@/lib/format'
import { queryClient } from '@/lib/queryClient'
import type { GateStatus, Job, JobStatus, JobType } from '@/lib/types'

const TERMINAL: ReadonlySet<JobStatus> = new Set(['DONE', 'FAILED', 'CANCELLED'])
const ACTIVE: ReadonlySet<JobStatus> = new Set(['RUNNING', 'COOLDOWN', 'QUEUED'])

export function isTerminal(status: JobStatus): boolean {
  return TERMINAL.has(status)
}

// 应用级单例：首次调用时才创建，避免在模块加载阶段就触碰 api / router
let state: ReturnType<typeof create> | null = null

function create() {
  const jobs = ref(new Map<number, Job>())
  const gate = ref<GateStatus | null>(null)
  const loaded = ref(false)

  // 正在执行的优先于排队中的，同类取最早的任务
  const activeJob = computed<Job | null>(() => {
    const active = [...jobs.value.values()].filter((j) => ACTIVE.has(j.status))
    active.sort((a, b) => Number(b.status !== 'QUEUED') - Number(a.status !== 'QUEUED') || a.id - b.id)
    return active[0] ?? null
  })

  // 有未结束任务的类型：后端不允许同类任务并行，入口按钮据此禁用
  const unfinishedTypes = computed<ReadonlySet<JobType>>(
    () => new Set([...jobs.value.values()].filter((j) => !isTerminal(j.status)).map((j) => j.type)),
  )

  function refreshData(): void {
    for (const key of ['followers', 'follower', 'groups', 'pending-unfollows']) {
      void queryClient.invalidateQueries({ queryKey: [key] })
    }
  }

  // 拉取快照期间收到的事件比快照新，快照到达后要重新应用
  let buffered: Job[] | null = null

  // 控制接口的响应可能早于事件流推送的新状态，旧版本不能覆盖新版本
  function isStale(job: Job, stored: Job | undefined): boolean {
    return stored !== undefined && isEarlierInstant(job.updatedAt, stored.updatedAt)
  }

  function applyJob(job: Job): void {
    if (isStale(job, jobs.value.get(job.id))) return
    buffered?.push(job)
    jobs.value.set(job.id, job)
    if (isTerminal(job.status)) refreshData()
  }

  async function resync(): Promise<void> {
    const hadActive = activeJob.value !== null
    buffered = []
    try {
      const [list, current] = await Promise.all([api<Job[]>('/api/jobs'), api<GateStatus>('/api/gate')])
      const next = new Map(list.map((j) => [j.id, j]))
      for (const job of buffered) if (!isStale(job, next.get(job.id))) next.set(job.id, job)
      jobs.value = next
      gate.value = current
      loaded.value = true
      // 断线期间任务可能已结束，页面数据要跟着刷新
      if (hadActive && activeJob.value === null) refreshData()
    } catch {
      // 拉取失败时保留现有状态，事件流会继续推送增量
    } finally {
      buffered = null
    }
  }

  let close: (() => void) | null = null
  let users = 0

  function start(): void {
    users++
    if (close) return
    close = connectEvents({
      job: applyJob,
      gate: (g) => {
        gate.value = g
      },
      onReconnect: () => void resync(),
    })
  }

  function stop(): void {
    users = Math.max(0, users - 1)
    if (users > 0) return
    close?.()
    close = null
  }

  return { jobs, gate, activeJob, unfinishedTypes, loaded, applyJob, start, stop }
}

export function useLiveState() {
  state ??= create()
  return state
}
