import { describe, expect, it } from 'vitest'

import {
  activityText,
  averagePaceSeconds,
  chunk,
  coverThumb,
  durationEstimateText,
  filenameFromDisposition,
  formatDate,
  hasFace,
  initialOf,
  isEarlierInstant,
  lastSyncedText,
  lastUpdateText,
} from './format'

describe('lastUpdateText', () => {
  const now = new Date('2026-11-30T12:00:00Z')

  it('没有投稿时间时显示未知', () => {
    expect(lastUpdateText(null, null, now)).toBe('最后更新：未知')
  })

  it('按整天数显示相对时间', () => {
    expect(lastUpdateText('2026-11-27T08:00:00Z', null, now)).toBe('最后更新：3 天前')
  })

  it('不足一天显示今天', () => {
    expect(lastUpdateText('2026-11-30T02:00:00Z', null, now)).toBe('最后更新：今天')
  })
})

describe('formatDate', () => {
  it('格式化为 yyyy-MM-dd，空值返回空串', () => {
    expect(formatDate('2024-03-05T10:00:00')).toBe('2024-03-05')
    expect(formatDate(null)).toBe('')
  })
})

describe('coverThumb', () => {
  it('给 B 站图片追加缩略图后缀并升级为 https', () => {
    expect(coverThumb('http://i0.hdslb.com/bfs/archive/a.jpg', 160, 90)).toBe(
      'https://i0.hdslb.com/bfs/archive/a.jpg@160w_90h_1c.webp',
    )
  })

  it('已有后缀或空地址时不再追加', () => {
    expect(coverThumb('https://i0.hdslb.com/a.jpg@100w.webp', 160, 90)).toBe(
      'https://i0.hdslb.com/a.jpg@100w.webp',
    )
    expect(coverThumb('', 160, 90)).toBe('')
  })
})

describe('hasFace / initialOf', () => {
  it('空地址和 B 站默认头像视为没有头像', () => {
    expect(hasFace('')).toBe(false)
    expect(hasFace('https://i0.hdslb.com/bfs/face/member/noface.jpg')).toBe(false)
    expect(hasFace('https://i0.hdslb.com/bfs/face/abc.jpg')).toBe(true)
  })

  it('取昵称首字符并转大写', () => {
    expect(initialOf('bilibili')).toBe('B')
    expect(initialOf('老番茄')).toBe('老')
    expect(initialOf('')).toBe('?')
  })
})

describe('chunk', () => {
  it('按大小切分数组', () => {
    expect(chunk([1, 2, 3, 4, 5], 2)).toEqual([[1, 2], [3, 4], [5]])
    expect(chunk([], 2)).toEqual([])
  })
})

describe('lastSyncedText', () => {
  const now = new Date(2026, 10, 30, 12, 0, 0)

  it('没有同步记录时显示尚未同步', () => {
    expect(lastSyncedText(null, now)).toBe('尚未同步')
  })

  it('一分钟内显示刚刚', () => {
    expect(lastSyncedText(new Date(2026, 10, 30, 11, 59, 30).toISOString(), now)).toBe('上次同步：刚刚')
  })

  it('一小时内按分钟显示', () => {
    expect(lastSyncedText(new Date(2026, 10, 30, 11, 15, 0).toISOString(), now)).toBe('上次同步：45 分钟前')
  })

  it('一天内按小时显示', () => {
    expect(lastSyncedText(new Date(2026, 10, 30, 2, 50, 0).toISOString(), now)).toBe('上次同步：9 小时前')
  })

  it('超过一天显示具体时间', () => {
    expect(lastSyncedText(new Date(2026, 10, 28, 9, 5, 0).toISOString(), now)).toBe('上次同步：2026-11-28 09:05')
  })
})

describe('activityText', () => {
  const now = new Date('2026-11-30T12:00:00Z')

  it('有最后投稿时间时显示几天前，忽略 quietSince', () => {
    expect(activityText('2026-11-20T12:00:00Z', '2026-01-01T00:00:00Z', now)).toBe('10 天前')
  })

  it('没有投稿时间但有 quietSince 时显示超过 N 天未更新', () => {
    expect(activityText(null, '2026-06-03T18:00:00Z', now)).toBe('超过 179 天未更新')
  })

  it('两者都没有时显示未知', () => {
    expect(activityText(null, null, now)).toBe('未知')
  })

  it('卡片文案带前缀', () => {
    expect(lastUpdateText(null, '2026-11-20T12:00:00Z', now)).toBe('最后更新：超过 10 天未更新')
  })
})

describe('averagePaceSeconds', () => {
  it('没有设置时使用默认节奏的平均间隔', () => {
    expect(averagePaceSeconds('NORMAL', null)).toBe(5.5)
    expect(averagePaceSeconds('NIGHT', null)).toBe(60)
  })

  it('有设置时取设置里的最小与最大值的平均', () => {
    const settings = { normalPaceMinSeconds: 2, normalPaceMaxSeconds: 4, nightPaceMinSeconds: 40, nightPaceMaxSeconds: 120 }
    expect(averagePaceSeconds('NORMAL', settings)).toBe(3)
    expect(averagePaceSeconds('NIGHT', settings)).toBe(80)
  })
})

describe('durationEstimateText', () => {
  it('不足一小时按分钟显示，至少 1 分钟', () => {
    expect(durationEstimateText(100, 5.5)).toBe('约 10 分钟')
    expect(durationEstimateText(3, 5.5)).toBe('约 1 分钟')
  })

  it('一小时以上按小时显示，保留一位小数', () => {
    expect(durationEstimateText(100, 60)).toBe('约 1.7 小时')
    expect(durationEstimateText(120, 60)).toBe('约 2 小时')
    expect(durationEstimateText(1000, 60)).toBe('约 17 小时')
  })

  it('人数为 0 时不显示估算', () => {
    expect(durationEstimateText(0, 60)).toBe('')
  })
})

describe('filenameFromDisposition', () => {
  it('取出 Content-Disposition 里的文件名', () => {
    expect(filenameFromDisposition('attachment; filename="bili-follower-20261130-1205.json"', 'x.json')).toBe(
      'bili-follower-20261130-1205.json',
    )
  })

  it('没有文件名时使用默认值', () => {
    expect(filenameFromDisposition(null, 'bili-follower.json')).toBe('bili-follower.json')
    expect(filenameFromDisposition('attachment', 'bili-follower.json')).toBe('bili-follower.json')
  })
})

describe('isEarlierInstant', () => {
  it('按时间先后比较，小数秒位数不同也可以', () => {
    expect(isEarlierInstant('2026-01-01T00:00:05Z', '2026-01-01T00:00:06Z')).toBe(true)
    expect(isEarlierInstant('2026-01-01T00:00:05.9Z', '2026-01-01T00:00:05.10Z')).toBe(false)
    expect(isEarlierInstant('2026-01-01T00:00:05.0001Z', '2026-01-01T00:00:05.000200Z')).toBe(true)
    expect(isEarlierInstant('2026-01-01T00:00:05Z', '2026-01-01T00:00:05.000000001Z')).toBe(true)
  })

  it('同一时间不算更早', () => {
    expect(isEarlierInstant('2026-01-01T00:00:05.0002Z', '2026-01-01T00:00:05.000200Z')).toBe(false)
  })
})
