import { computed, ref, type ComputedRef, type Ref } from 'vue'

export interface ToggleOptions {
  /** 按住 shift 时从上次点击的卡片连选到本次点击的卡片。 */
  shift?: boolean
  /** 当前列表的显示顺序，连选区间按它计算。 */
  orderedMids?: number[]
}

export interface Selection {
  selected: Ref<Set<number>>
  toggle(mid: number, opts?: ToggleOptions): void
  selectAll(mids: number[]): void
  clear(): void
  count: ComputedRef<number>
}

/** 多选状态。每次变更都替换 Set，保证依赖它的计算属性一定会更新。 */
export function useSelection(): Selection {
  const selected = ref(new Set<number>()) as Ref<Set<number>>
  let anchor: number | null = null

  function toggle(mid: number, opts: ToggleOptions = {}): void {
    const ordered = opts.orderedMids ?? []
    const from = anchor === null ? -1 : ordered.indexOf(anchor)
    const to = ordered.indexOf(mid)

    const next = new Set(selected.value)
    if (opts.shift && from >= 0 && to >= 0) {
      const [start, end] = from <= to ? [from, to] : [to, from]
      for (const m of ordered.slice(start, end + 1)) next.add(m)
    } else if (next.has(mid)) {
      next.delete(mid)
    } else {
      next.add(mid)
    }
    anchor = mid
    selected.value = next
  }

  function selectAll(mids: number[]): void {
    selected.value = new Set([...selected.value, ...mids])
  }

  function clear(): void {
    anchor = null
    selected.value = new Set()
  }

  const count = computed(() => selected.value.size)

  return { selected, toggle, selectAll, clear, count }
}
