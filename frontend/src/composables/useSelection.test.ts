import { describe, expect, it } from 'vitest'

import { useSelection } from './useSelection'

describe('useSelection', () => {
  it('toggle 添加未选中的 mid，再次 toggle 移除', () => {
    const { selected, toggle, count } = useSelection()

    toggle(1)
    toggle(2)
    expect([...selected.value]).toEqual([1, 2])
    expect(count.value).toBe(2)

    toggle(1)
    expect([...selected.value]).toEqual([2])
    expect(count.value).toBe(1)
  })

  it('shift 连选按 orderedMids 选中上次点击到本次点击之间的区间', () => {
    const { selected, toggle } = useSelection()
    const ordered = [10, 20, 30, 40, 50]

    toggle(20)
    toggle(40, { shift: true, orderedMids: ordered })

    expect([...selected.value].sort((a, b) => a - b)).toEqual([20, 30, 40])
  })

  it('shift 连选支持向前选择，并保留区间外已选项', () => {
    const { selected, toggle } = useSelection()
    const ordered = [10, 20, 30, 40, 50]

    toggle(50)
    toggle(40)
    toggle(10, { shift: true, orderedMids: ordered })

    expect([...selected.value].sort((a, b) => a - b)).toEqual([10, 20, 30, 40, 50])
  })

  it('没有锚点时 shift 点击等同普通 toggle', () => {
    const { selected, toggle } = useSelection()

    toggle(30, { shift: true, orderedMids: [10, 20, 30] })

    expect([...selected.value]).toEqual([30])
  })

  it('锚点不在 orderedMids 中时 shift 点击等同普通 toggle', () => {
    const { selected, toggle } = useSelection()

    toggle(99)
    toggle(20, { shift: true, orderedMids: [10, 20, 30] })

    expect([...selected.value].sort((a, b) => a - b)).toEqual([20, 99])
  })

  it('selectAll 合并选中，clear 清空', () => {
    const { selected, toggle, selectAll, clear, count } = useSelection()

    toggle(1)
    selectAll([1, 2, 3])
    expect(count.value).toBe(3)

    clear()
    expect(selected.value.size).toBe(0)
    expect(count.value).toBe(0)
  })

  it('clear 后 shift 点击不再使用旧锚点', () => {
    const { selected, toggle, clear } = useSelection()

    toggle(10)
    clear()
    toggle(30, { shift: true, orderedMids: [10, 20, 30] })

    expect([...selected.value]).toEqual([30])
  })
})
