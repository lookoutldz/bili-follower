<script setup lang="ts">
import {
  ArrowDownUpIcon,
  ChevronDownIcon,
  FolderInputIcon,
  FolderMinusIcon,
  FolderPlusIcon,
  ListChecksIcon,
  SearchIcon,
  SlidersHorizontalIcon,
  UserMinusIcon,
  UsersIcon,
  XIcon,
} from '@lucide/vue'
import { useInfiniteQuery } from '@tanstack/vue-query'
import { watchDebounced } from '@vueuse/core'
import { computed, ref, watch } from 'vue'

import FollowerDrawer from '@/components/FollowerDrawer.vue'
import FollowerGrid from '@/components/FollowerGrid.vue'
import GroupDialogs from '@/components/GroupDialogs.vue'
import GroupSidebar from '@/components/GroupSidebar.vue'
import SelectionBar from '@/components/SelectionBar.vue'
import SyncButton from '@/components/SyncButton.vue'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { useFollowerFilters } from '@/composables/useFollowerFilters'
import { useGroups } from '@/composables/useGroups'
import { useMemberActions } from '@/composables/useMemberActions'
import { useSelection } from '@/composables/useSelection'
import { api } from '@/lib/api'
import { groupForScope, groupKey, scopeOf, type GroupAction } from '@/lib/groups'
import { selectionAfterAction } from '@/lib/members'
import type { Follower, FollowerSort, Group, PageResponse } from '@/lib/types'
import { cn } from '@/lib/utils'

const PAGE_SIZE = 100

const groupsQuery = useGroups()
const groups = computed(() => groupsQuery.data.value ?? [])

const { query, setScope, reset } = useFollowerFilters()
const selection = useSelection()
const actions = useMemberActions()

const active = computed(() => groupForScope(groups.value, query.value.scope, query.value.tagId))
const customGroups = computed(() => groups.value.filter((g) => g.kind === 'CUSTOM'))
const specialGroup = computed(() => groups.value.find((g) => g.kind === 'SPECIAL_FOLLOW'))

function selectGroup(group: Group): void {
  const { scope, tagId } = scopeOf(group)
  setScope(scope, tagId)
}

// 切换分组时清空选择；同一分组内翻页、筛选都保留选择
watch(
  () => `${query.value.scope}:${query.value.tagId ?? ''}`,
  () => selection.clear(),
)

// ---- 搜索、筛选与排序 ----
const search = ref(query.value.q)
watchDebounced(
  search,
  (value) => {
    query.value = { ...query.value, q: value.trim(), page: 1 }
  },
  { debounce: 300 },
)

const inactiveOptions = [
  { value: 'any', label: '不限' },
  { value: '3', label: '3 个月没更新' },
  { value: '6', label: '6 个月没更新' },
  { value: '12', label: '一年没更新' },
]
const sortOptions: { value: FollowerSort; label: string }[] = [
  { value: 'FOLLOWED_DESC', label: '最近关注' },
  { value: 'FOLLOWED_ASC', label: '最早关注' },
  { value: 'LAST_UPLOAD_DESC', label: '最近更新' },
  { value: 'NAME_ASC', label: '按昵称' },
]

const inactiveValue = computed({
  get: () => (query.value.inactiveMonths === null ? 'any' : String(query.value.inactiveMonths)),
  set: (value: string) => {
    query.value = { ...query.value, inactiveMonths: value === 'any' ? null : Number(value), page: 1 }
  },
})
const sortValue = computed({
  get: () => query.value.sort,
  set: (value: string) => {
    query.value = { ...query.value, sort: value as FollowerSort, page: 1 }
  },
})
function setFlag(key: 'mutual' | 'verified', on: boolean): void {
  query.value = { ...query.value, [key]: on ? true : null, page: 1 }
}

const activeFilters = computed(() => {
  const list: { key: string; label: string; clear: () => void }[] = []
  if (query.value.mutual) list.push({ key: 'mutual', label: '互关', clear: () => setFlag('mutual', false) })
  if (query.value.verified) list.push({ key: 'verified', label: '已认证', clear: () => setFlag('verified', false) })
  if (query.value.inactiveMonths !== null) {
    const label = inactiveOptions.find((o) => o.value === inactiveValue.value)?.label ?? ''
    list.push({ key: 'inactive', label, clear: () => (inactiveValue.value = 'any') })
  }
  return list
})
const filtering = computed(() => activeFilters.value.length > 0 || query.value.q !== '')
const sortLabel = computed(() => sortOptions.find((o) => o.value === query.value.sort)?.label)

function clearFilters(): void {
  const { scope, tagId, sort } = query.value
  reset()
  query.value = { ...query.value, scope, tagId, sort }
  search.value = ''
}

// ---- 关注列表（分页加载）----
const params = computed(() => {
  const { page: _page, ...rest } = query.value
  return rest
})

const list = useInfiniteQuery({
  queryKey: computed(() => ['followers', params.value]),
  queryFn: ({ pageParam }) => {
    const p = params.value
    return api<PageResponse<Follower>>('/api/followers', {
      query: {
        scope: p.scope,
        tagId: p.scope === 'GROUP' ? p.tagId : undefined,
        q: p.q || undefined,
        mutual: p.mutual ?? undefined,
        verified: p.verified ?? undefined,
        inactiveMonths: p.inactiveMonths ?? undefined,
        sort: p.sort,
        page: pageParam,
        size: PAGE_SIZE,
      },
    })
  },
  initialPageParam: 1,
  getNextPageParam: (last) => (last.page * last.size < last.total ? last.page + 1 : undefined),
})

const items = computed(() => list.data.value?.pages.flatMap((p) => p.items) ?? [])
const total = computed(() => list.data.value?.pages[0]?.total ?? null)
const listKey = computed(() => JSON.stringify(params.value))

function loadMore(): void {
  if (list.hasNextPage.value && !list.isFetchingNextPage.value) void list.fetchNextPage()
}

function toggle(mid: number, event: MouseEvent): void {
  selection.toggle(mid, { shift: event.shiftKey, orderedMids: items.value.map((f) => f.mid) })
}

// ---- 批量操作 ----
const selectedMids = computed(() => [...selection.selected.value])
const allLoadedSelected = computed(() => items.value.every((f) => selection.selected.value.has(f.mid)))
const moveTargets = computed(() =>
  customGroups.value.filter((g) => !active.value || groupKey(g) !== groupKey(active.value)),
)
const addTargets = computed(() =>
  [specialGroup.value, ...customGroups.value].filter(
    (g): g is Group => !!g && (!active.value || groupKey(g) !== groupKey(active.value)),
  ),
)

/** 操作的是当前选择时，完成后只保留失败的人为选中；拖动未选中的卡片不影响已有选择。 */
function updateSelection(acted: number[], failed: number[]): void {
  const next = selectionAfterAction(selection.selected.value, acted, failed)
  if (next === selection.selected.value) return
  selection.clear()
  selection.selectAll([...next])
}

async function changeMembers(op: 'move' | 'add' | 'remove', group: Group, mids = selectedMids.value) {
  if (mids.length === 0 || actions.busy.value) return
  const result = await actions.changeMembers(op, group, mids)
  updateSelection(mids, result.failed)
}

async function addPending(): Promise<void> {
  if (actions.busy.value) return
  const mids = selectedMids.value
  const result = await actions.addPending(mids)
  updateSelection(mids, result.failed)
}

// ---- 拖放：拖动已选卡片时带上全部已选 ----
const dragging = ref<number[] | null>(null)

function onCardDragstart(follower: Follower, event: DragEvent): void {
  const mids = selection.selected.value.has(follower.mid) ? selectedMids.value : [follower.mid]
  dragging.value = mids
  const transfer = event.dataTransfer
  if (!transfer) return
  transfer.effectAllowed = 'copyMove'
  transfer.setData('text/plain', mids.join(','))

  const ghost = document.createElement('div')
  ghost.textContent = mids.length > 1 ? `${mids.length} 人` : follower.uname
  ghost.style.cssText =
    'position:fixed;top:-200px;left:0;padding:6px 12px;border-radius:999px;font:600 13px system-ui,sans-serif;' +
    'background:var(--primary);color:var(--primary-foreground);box-shadow:0 8px 24px -8px rgb(251 114 153 / .6);white-space:nowrap'
  document.body.appendChild(ghost)
  transfer.setDragImage(ghost, 18, 16)
  window.setTimeout(() => ghost.remove(), 0)
}

function onDrop(group: Group): void {
  const mids = dragging.value
  dragging.value = null
  if (!mids?.length) return
  void changeMembers(group.kind === 'CUSTOM' ? 'move' : 'add', group, mids)
}

// ---- 分组管理与抽屉 ----
const groupAction = ref<GroupAction | null>(null)
const drawer = ref<Follower | null>(null)

function onGroupCreated(group: Group): void {
  selectGroup(group)
}
function onGroupDeleted(group: Group): void {
  if (active.value && groupKey(active.value) === groupKey(group)) setScope('ALL')
}

const title = computed(() => active.value?.name ?? (groupsQuery.isLoading.value ? '' : '全部关注'))
</script>

<template>
  <div class="flex h-full min-h-0">
    <GroupSidebar
      :groups="groupsQuery.data.value"
      :loading="groupsQuery.isLoading.value"
      :error="groupsQuery.error.value"
      :active="active"
      :dragging="dragging !== null"
      @select="selectGroup"
      @create="groupAction = { type: 'create' }"
      @rename="(group) => (groupAction = { type: 'rename', group })"
      @remove="(group) => (groupAction = { type: 'delete', group })"
      @drop="onDrop"
      @retry="groupsQuery.refetch()"
    />

    <section class="relative flex min-w-0 flex-1 flex-col" :aria-label="title">
      <header class="flex flex-wrap items-center gap-x-4 gap-y-3 px-6 pt-5 pb-4">
        <div class="flex min-w-0 items-baseline gap-2.5">
          <h1 class="truncate text-[22px] leading-7 font-semibold tracking-tight">{{ title }}</h1>
          <span v-if="total !== null" class="shrink-0 text-sm text-muted-foreground tabular-nums">
            <template v-if="filtering && active">{{ total }} / {{ active.count }} 人</template>
            <template v-else>{{ total }} 人</template>
          </span>
        </div>

        <div class="ml-auto flex items-center gap-2">
          <label
            class="flex h-9 w-60 items-center gap-2 rounded-xl border bg-card px-3 text-sm transition-[border-color,box-shadow] focus-within:border-ring focus-within:ring-3 focus-within:ring-ring/30"
          >
            <SearchIcon class="size-4 shrink-0 text-muted-foreground" />
            <input
              v-model="search"
              type="search"
              placeholder="搜索昵称、签名"
              aria-label="搜索"
              class="min-w-0 flex-1 bg-transparent outline-none placeholder:text-muted-foreground [&::-webkit-search-cancel-button]:hidden"
            />
            <button
              v-if="search"
              type="button"
              aria-label="清空搜索"
              class="rounded-md p-0.5 text-muted-foreground hover:text-foreground"
              @click="search = ''"
            >
              <XIcon class="size-3.5" />
            </button>
          </label>

          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <Button variant="outline" class="h-9 rounded-xl bg-card px-3">
                <SlidersHorizontalIcon />
                筛选
                <span
                  v-if="activeFilters.length"
                  class="flex size-4.5 items-center justify-center rounded-full bg-primary text-[11px] font-semibold text-primary-foreground tabular-nums"
                >
                  {{ activeFilters.length }}
                </span>
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" class="w-48">
              <DropdownMenuCheckboxItem
                :model-value="query.mutual === true"
                @update:model-value="(v: boolean) => setFlag('mutual', v)"
                @select.prevent
              >
                只看互关
              </DropdownMenuCheckboxItem>
              <DropdownMenuCheckboxItem
                :model-value="query.verified === true"
                @update:model-value="(v: boolean) => setFlag('verified', v)"
                @select.prevent
              >
                只看已认证
              </DropdownMenuCheckboxItem>
              <DropdownMenuSeparator />
              <DropdownMenuLabel class="text-xs font-normal text-muted-foreground">更新情况</DropdownMenuLabel>
              <DropdownMenuRadioGroup v-model="inactiveValue">
                <DropdownMenuRadioItem
                  v-for="option in inactiveOptions"
                  :key="option.value"
                  :value="option.value"
                  @select.prevent
                >
                  {{ option.label }}
                </DropdownMenuRadioItem>
              </DropdownMenuRadioGroup>
            </DropdownMenuContent>
          </DropdownMenu>

          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <Button variant="outline" class="h-9 rounded-xl bg-card px-3">
                <ArrowDownUpIcon />
                {{ sortLabel }}
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" class="w-36">
              <DropdownMenuRadioGroup v-model="sortValue">
                <DropdownMenuRadioItem v-for="option in sortOptions" :key="option.value" :value="option.value">
                  {{ option.label }}
                </DropdownMenuRadioItem>
              </DropdownMenuRadioGroup>
            </DropdownMenuContent>
          </DropdownMenu>

          <SyncButton />
        </div>

        <div v-if="activeFilters.length" class="flex w-full flex-wrap items-center gap-1.5">
          <button
            v-for="filter in activeFilters"
            :key="filter.key"
            type="button"
            class="flex h-7 items-center gap-1 rounded-full bg-accent pr-2 pl-3 text-xs font-medium text-accent-foreground transition-colors hover:bg-primary/15"
            :aria-label="`取消筛选：${filter.label}`"
            @click="filter.clear()"
          >
            {{ filter.label }}
            <XIcon class="size-3.5" />
          </button>
          <button
            type="button"
            class="h-7 rounded-full px-2 text-xs text-muted-foreground hover:text-foreground"
            @click="clearFilters"
          >
            清除筛选
          </button>
        </div>
      </header>

      <FollowerGrid
        :key="listKey"
        class="min-h-0 flex-1"
        :items="items"
        :selected="selection.selected.value"
        :loading="list.isLoading.value"
        :error="list.isError.value && items.length === 0 ? list.error.value : null"
        :has-more="list.hasNextPage.value"
        :loading-more="list.isFetchingNextPage.value"
        @load-more="loadMore"
        @retry="list.refetch()"
        @toggle="toggle"
        @open="(follower) => (drawer = follower)"
        @card-dragstart="onCardDragstart"
        @card-dragend="dragging = null"
      >
        <template #empty>
          <div class="flex size-12 items-center justify-center rounded-2xl bg-accent text-primary">
            <SearchIcon v-if="filtering" class="size-6" />
            <UsersIcon v-else class="size-6" />
          </div>
          <template v-if="filtering">
            <div class="text-base font-medium">没有符合条件的人</div>
            <p class="text-sm text-muted-foreground">换个关键词，或者放宽筛选条件。</p>
            <Button variant="outline" class="mt-1" @click="clearFilters">清除筛选</Button>
          </template>
          <template v-else>
            <div class="text-base font-medium">这个分组还没有人</div>
            <p class="text-sm text-muted-foreground">在其他分组选中卡片，拖到左侧的分组上就能移进来。</p>
          </template>
        </template>
      </FollowerGrid>

      <div class="pointer-events-none absolute inset-x-0 bottom-6 flex justify-center px-6">
        <SelectionBar :count="selection.count.value" :busy="actions.busy.value" @clear="selection.clear()">
          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <Button variant="ghost" :disabled="actions.busy.value">
                <FolderInputIcon />
                移到分组
                <ChevronDownIcon class="opacity-60" />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent side="top" align="start" class="max-h-80 w-48">
              <DropdownMenuLabel class="text-xs font-normal text-muted-foreground">
                从原来的分组移出，只放进
              </DropdownMenuLabel>
              <DropdownMenuItem
                v-for="group in moveTargets"
                :key="groupKey(group)"
                @select="changeMembers('move', group)"
              >
                <span class="flex-1 truncate">{{ group.name }}</span>
                <span class="text-xs text-muted-foreground tabular-nums">{{ group.count }}</span>
              </DropdownMenuItem>
              <DropdownMenuItem v-if="moveTargets.length === 0" disabled>没有其他分组</DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>

          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <Button variant="ghost" :disabled="actions.busy.value">
                <FolderPlusIcon />
                加入分组
                <ChevronDownIcon class="opacity-60" />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent side="top" align="start" class="max-h-80 w-48">
              <DropdownMenuLabel class="text-xs font-normal text-muted-foreground">
                保留原来的分组，再加入
              </DropdownMenuLabel>
              <DropdownMenuItem
                v-for="group in addTargets"
                :key="groupKey(group)"
                @select="changeMembers('add', group)"
              >
                <span :class="cn('flex-1 truncate', group.kind === 'SPECIAL_FOLLOW' && 'text-amber-600 dark:text-amber-300')">
                  {{ group.name }}
                </span>
                <span class="text-xs text-muted-foreground tabular-nums">{{ group.count }}</span>
              </DropdownMenuItem>
              <DropdownMenuItem v-if="addTargets.length === 0" disabled>没有其他分组</DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>

          <Button
            v-if="active?.kind === 'CUSTOM'"
            variant="ghost"
            :disabled="actions.busy.value"
            @click="changeMembers('remove', active)"
          >
            <FolderMinusIcon />
            移出当前分组
          </Button>

          <Button variant="ghost" :disabled="actions.busy.value" @click="addPending">
            <UserMinusIcon />
            加入待取关
          </Button>

          <Button
            v-if="!allLoadedSelected"
            variant="ghost"
            class="text-muted-foreground"
            @click="selection.selectAll(items.map((f) => f.mid))"
          >
            <ListChecksIcon />
            全选已加载
          </Button>
        </SelectionBar>
      </div>
    </section>

    <GroupDialogs v-model:action="groupAction" @created="onGroupCreated" @deleted="onGroupDeleted" />
    <FollowerDrawer v-model:follower="drawer" />
  </div>
</template>
