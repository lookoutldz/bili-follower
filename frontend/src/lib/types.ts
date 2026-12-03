/** 后端接口的 JSON 结构。 */

export type GroupKind = 'ALL' | 'UNGROUPED' | 'CUSTOM' | 'SPECIAL_FOLLOW' | 'DEACTIVATED'

export interface Group {
  kind: GroupKind
  tagId: number | null
  name: string
  count: number
}

export type FollowerScope = 'ALL' | 'UNGROUPED' | 'GROUP' | 'DEACTIVATED'
export type FollowerSort = 'FOLLOWED_DESC' | 'FOLLOWED_ASC' | 'LAST_UPLOAD_DESC' | 'NAME_ASC'

export interface VideoBrief {
  bvid: string
  title: string
  cover: string
  pubAt: string | null
}

export interface Follower {
  mid: number
  uname: string
  face: string
  sign: string
  officialDesc: string | null
  isMutual: boolean
  isDeactivated: boolean
  isSpecial: boolean
  isPending: boolean
  followedAt: string | null
  lastUploadAt: string | null
  quietSince: string | null
  tagIds: number[]
  recentVideos: VideoBrief[]
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  total: number
}

export interface ErrorBody {
  code: string
  message: string
  retryAfterSeconds?: number | null
}

export interface GroupMembersResult {
  succeeded: number[]
  failed: number[]
  error: ErrorBody | null
}

/** 特别关注的 tagId。 */
export const SPECIAL_TAG_ID = -10

export interface SyncResult {
  followers: number
  groups: number
  removed: number
  incomplete: boolean
}

export interface SyncStatus {
  lastSyncedAt: string | null
}

export type GateMode = 'OPEN' | 'COOLDOWN' | 'STOPPED'

export interface GateStatus {
  mode: GateMode
  cooldownUntil: string | null
  retryAfterSeconds: number | null
  consecutiveHits: number
}

export type JobType = 'SYNC_FEED' | 'FETCH_UPLOADS' | 'UNFOLLOW' | 'FOLLOW_IMPORT'
export type JobStatus =
  | 'QUEUED'
  | 'RUNNING'
  | 'PAUSED'
  | 'COOLDOWN'
  | 'STOPPED_RISK'
  | 'DONE'
  | 'FAILED'
  | 'CANCELLED'
export type JobPace = 'NORMAL' | 'NIGHT'

export interface Job {
  id: number
  type: JobType
  status: JobStatus
  pace: JobPace
  total: number | null
  done: number
  failed: number
  message: string | null
  createdAt: string
  startedAt: string | null
  finishedAt: string | null
  cooldownUntil: string | null
  /** 同一任务的版本先后，用来丢弃过期的副本 */
  updatedAt: string
}

export interface AppSettings {
  normalPaceMinSeconds: number
  normalPaceMaxSeconds: number
  nightPaceMinSeconds: number
  nightPaceMaxSeconds: number
  feedLookbackDays: number
  relationWriteCap: number
  cooldownBaseMinutes: number
  cooldownMaxMinutes: number
  maxConsecutiveHits: number
}

export interface ImportPreviewItem {
  mid: number
  uname: string
  alreadyFollowing: boolean
}

export interface ImportPreview {
  items: ImportPreviewItem[]
  total: number
  alreadyFollowing: number
}

export type UiKind = 'WINDOW' | 'BROWSER' | 'NONE'

export interface AppInfo {
  ui: UiKind
}
