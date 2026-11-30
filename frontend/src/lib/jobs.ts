import type { Job, JobPace, JobStatus, JobType } from './types'

export const JOB_TYPE_LABEL: Record<JobType, string> = {
  SYNC_FEED: '获取最近视频（动态）',
  FETCH_UPLOADS: '补全投稿',
  UNFOLLOW: '执行取关',
  FOLLOW_IMPORT: '导入关注',
}

export const JOB_STATUS_LABEL: Record<JobStatus, string> = {
  QUEUED: '排队中',
  RUNNING: '运行中',
  PAUSED: '已暂停',
  COOLDOWN: '风控冷却中',
  STOPPED_RISK: '因风控停止',
  DONE: '已完成',
  FAILED: '失败',
  CANCELLED: '已取消',
}

export const JOB_PACE_LABEL: Record<JobPace, string> = {
  NORMAL: '正常节奏',
  NIGHT: '夜间慢速',
}

const FINISHED: ReadonlySet<JobStatus> = new Set(['DONE', 'FAILED', 'CANCELLED'])

export function isFinished(job: Job): boolean {
  return FINISHED.has(job.status)
}

/** 进度百分比；总数未知或为 0 时返回 null。 */
export function progressPercent(job: Job): number | null {
  if (job.total === null || job.total <= 0) return null
  return Math.min(100, Math.round((job.done / job.total) * 100))
}
