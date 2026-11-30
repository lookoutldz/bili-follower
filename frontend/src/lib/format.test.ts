import { describe, expect, it } from 'vitest'

import { chunk, coverThumb, formatDate, hasFace, initialOf, lastSyncedText, lastUpdateText } from './format'

describe('lastUpdateText', () => {
  const now = new Date('2026-11-30T12:00:00Z')

  it('没有投稿时间时显示未知', () => {
    expect(lastUpdateText(null, now)).toBe('最后更新：未知')
  })

  it('按整天数显示相对时间', () => {
    expect(lastUpdateText('2026-11-27T08:00:00Z', now)).toBe('最后更新：3 天前')
  })

  it('不足一天显示今天', () => {
    expect(lastUpdateText('2026-11-30T02:00:00Z', now)).toBe('最后更新：今天')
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
