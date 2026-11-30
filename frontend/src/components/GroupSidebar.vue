<script setup lang="ts">
import {
  EllipsisIcon,
  FolderIcon,
  InboxIcon,
  PencilIcon,
  PlusIcon,
  RotateCwIcon,
  StarIcon,
  Trash2Icon,
  UserMinusIcon,
  UsersIcon,
  UserXIcon,
} from '@lucide/vue'
import { computed, ref, type Component } from 'vue'

import { Button } from '@/components/ui/button'
import {
  ContextMenu,
  ContextMenuContent,
  ContextMenuItem,
  ContextMenuTrigger,
} from '@/components/ui/context-menu'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { Skeleton } from '@/components/ui/skeleton'
import { canDropOn, groupKey } from '@/lib/groups'
import type { Group, GroupKind } from '@/lib/types'
import { cn } from '@/lib/utils'

const props = defineProps<{
  groups: Group[] | undefined
  loading: boolean
  error: Error | null
  active: Group | undefined
  /** 正在拖动卡片时为 true。 */
  dragging: boolean
}>()

const emit = defineEmits<{
  select: [group: Group]
  create: []
  rename: [group: Group]
  remove: [group: Group]
  drop: [group: Group]
  retry: []
}>()

const icons: Record<GroupKind, Component> = {
  ALL: UsersIcon,
  UNGROUPED: InboxIcon,
  SPECIAL_FOLLOW: StarIcon,
  CUSTOM: FolderIcon,
  DEACTIVATED: UserXIcon,
  PENDING: UserMinusIcon,
}

const sections = computed(() => {
  const all = props.groups ?? []
  return {
    top: all.filter((g) => g.kind === 'ALL' || g.kind === 'UNGROUPED' || g.kind === 'SPECIAL_FOLLOW'),
    custom: all.filter((g) => g.kind === 'CUSTOM'),
    bottom: all.filter((g) => g.kind === 'DEACTIVATED' || g.kind === 'PENDING'),
  }
})

const activeKey = computed(() => (props.active ? groupKey(props.active) : ''))
const overKey = ref('')

function onDragover(event: DragEvent, group: Group): void {
  if (!props.dragging || !canDropOn(group, props.active)) {
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'none'
    return
  }
  event.preventDefault()
  if (event.dataTransfer) event.dataTransfer.dropEffect = group.kind === 'CUSTOM' ? 'move' : 'copy'
  overKey.value = groupKey(group)
}

function onDragleave(event: DragEvent, group: Group): void {
  const next = event.relatedTarget as Node | null
  if (next && (event.currentTarget as HTMLElement).contains(next)) return
  if (overKey.value === groupKey(group)) overKey.value = ''
}

function onDrop(event: DragEvent, group: Group): void {
  event.preventDefault()
  overKey.value = ''
  if (canDropOn(group, props.active)) emit('drop', group)
}

function itemClass(group: Group): string {
  const key = groupKey(group)
  const isActive = key === activeKey.value
  const isOver = key === overKey.value
  const droppable = props.dragging && canDropOn(group, props.active)
  return cn(
    'flex h-9 w-full items-center gap-2.5 rounded-xl px-2.5 text-left text-[13px] outline-none transition-[background-color,color,box-shadow] duration-150',
    'text-foreground/80 hover:bg-muted hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50',
    isActive && 'bg-sidebar-accent font-medium text-sidebar-accent-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground',
    group.kind === 'DEACTIVATED' && !isActive && 'text-destructive hover:text-destructive',
    props.dragging && !droppable && 'opacity-45',
    droppable && 'ring-1 ring-primary/25 ring-inset',
    isOver && 'bg-accent text-accent-foreground ring-2 ring-primary',
  )
}

function hint(group: Group): string {
  return group.kind === 'CUSTOM' ? '移到这里' : '加入'
}
</script>

<template>
  <aside class="flex h-full w-60 shrink-0 flex-col border-r bg-sidebar" aria-label="分组">
    <div class="flex h-14 shrink-0 items-center justify-between px-4">
      <h2 class="text-[15px] font-semibold tracking-tight">分组</h2>
      <Button variant="ghost" size="icon-sm" title="新建分组" aria-label="新建分组" @click="emit('create')">
        <PlusIcon />
      </Button>
    </div>

    <div v-if="loading" class="flex flex-col gap-1.5 px-3" aria-busy="true">
      <Skeleton v-for="i in 8" :key="i" class="h-9 rounded-xl" />
    </div>

    <div v-else-if="error" class="mx-3 rounded-xl bg-destructive/5 p-3 text-sm" role="alert">
      <p class="text-destructive">分组加载失败</p>
      <p class="mt-1 text-xs text-muted-foreground">{{ error.message }}</p>
      <Button variant="outline" size="sm" class="mt-2" @click="emit('retry')">
        <RotateCwIcon />
        重试
      </Button>
    </div>

    <nav v-else class="flex min-h-0 flex-1 flex-col overflow-y-auto px-3 pb-4">
      <ul class="flex flex-col gap-0.5">
        <li v-for="group in sections.top" :key="groupKey(group)">
          <button
            type="button"
            :class="itemClass(group)"
            :aria-current="groupKey(group) === activeKey ? 'page' : undefined"
            @click="emit('select', group)"
            @dragover="onDragover($event, group)"
            @dragleave="onDragleave($event, group)"
            @drop="onDrop($event, group)"
          >
            <component
              :is="icons[group.kind]"
              :class="cn('size-4 shrink-0 opacity-70', group.kind === 'SPECIAL_FOLLOW' && 'text-amber-500 opacity-100')"
            />
            <span class="flex-1 truncate">{{ group.name }}</span>
            <span v-if="groupKey(group) === overKey" class="text-xs font-medium">{{ hint(group) }}</span>
            <span v-else class="text-xs tabular-nums opacity-60">{{ group.count }}</span>
          </button>
        </li>
      </ul>

      <div class="mt-4 mb-1 flex items-center justify-between px-2.5 text-xs text-muted-foreground">
        <span>我的分组</span>
        <span class="tabular-nums">{{ sections.custom.length }}</span>
      </div>
      <ul class="flex flex-col gap-0.5">
        <li v-for="group in sections.custom" :key="groupKey(group)" class="group/row relative">
          <ContextMenu>
            <ContextMenuTrigger as-child>
              <button
                type="button"
                :class="itemClass(group)"
                :aria-current="groupKey(group) === activeKey ? 'page' : undefined"
                @click="emit('select', group)"
                @dragover="onDragover($event, group)"
                @dragleave="onDragleave($event, group)"
                @drop="onDrop($event, group)"
              >
                <FolderIcon class="size-4 shrink-0 opacity-60" />
                <span class="flex-1 truncate" :title="group.name">{{ group.name }}</span>
                <span v-if="groupKey(group) === overKey" class="text-xs font-medium">{{ hint(group) }}</span>
                <span v-else class="text-xs tabular-nums opacity-60 transition-opacity group-hover/row:opacity-0 group-focus-within/row:opacity-0">
                  {{ group.count }}
                </span>
              </button>
            </ContextMenuTrigger>
            <ContextMenuContent class="w-36">
              <ContextMenuItem @select="emit('rename', group)">
                <PencilIcon />
                重命名
              </ContextMenuItem>
              <ContextMenuItem variant="destructive" @select="emit('remove', group)">
                <Trash2Icon />
                删除分组
              </ContextMenuItem>
            </ContextMenuContent>
          </ContextMenu>
          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <button
                type="button"
                :aria-label="`${group.name} 的更多操作`"
                :class="dragging && 'pointer-events-none'"
                class="absolute top-1/2 right-1.5 flex size-6 -translate-y-1/2 items-center justify-center rounded-md text-muted-foreground opacity-0 outline-none transition-opacity group-hover/row:opacity-100 hover:bg-background hover:text-foreground focus-visible:opacity-100 focus-visible:ring-2 focus-visible:ring-ring/50 data-[state=open]:opacity-100"
              >
                <EllipsisIcon class="size-4" />
              </button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="start" side="right" class="w-36">
              <DropdownMenuItem @select="emit('rename', group)">
                <PencilIcon />
                重命名
              </DropdownMenuItem>
              <DropdownMenuItem variant="destructive" @select="emit('remove', group)">
                <Trash2Icon />
                删除分组
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </li>
        <li v-if="sections.custom.length === 0">
          <button
            type="button"
            class="flex h-9 w-full items-center gap-2 rounded-xl border border-dashed px-2.5 text-[13px] text-muted-foreground transition-colors hover:border-primary/40 hover:text-foreground"
            @click="emit('create')"
          >
            <PlusIcon class="size-4" />
            新建第一个分组
          </button>
        </li>
      </ul>

      <ul class="mt-4 flex flex-col gap-0.5 border-t pt-3">
        <li v-for="group in sections.bottom" :key="groupKey(group)">
          <button
            type="button"
            :class="itemClass(group)"
            :aria-current="groupKey(group) === activeKey ? 'page' : undefined"
            @click="emit('select', group)"
            @dragover="onDragover($event, group)"
          >
            <component :is="icons[group.kind]" class="size-4 shrink-0 opacity-70" />
            <span class="flex-1 truncate">{{ group.name }}</span>
            <span class="text-xs tabular-nums opacity-60">{{ group.count }}</span>
          </button>
        </li>
      </ul>

      <button
        type="button"
        class="mt-3 flex h-9 w-full items-center gap-2.5 rounded-xl px-2.5 text-[13px] text-primary outline-none transition-colors hover:bg-accent focus-visible:ring-3 focus-visible:ring-ring/50"
        @click="emit('create')"
      >
        <PlusIcon class="size-4" />
        新建分组
      </button>
    </nav>
  </aside>
</template>
