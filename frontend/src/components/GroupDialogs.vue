<script setup lang="ts">
import { useMutation, useQueryClient } from '@tanstack/vue-query'
import { computed, ref, watch } from 'vue'
import { toast } from 'vue-sonner'

import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { api } from '@/lib/api'
import { MAX_GROUP_NAME_LENGTH, type GroupAction } from '@/lib/groups'
import type { Group } from '@/lib/types'

const action = defineModel<GroupAction | null>('action', { required: true })
const emit = defineEmits<{ created: [group: Group]; deleted: [group: Group] }>()

const queryClient = useQueryClient()
const name = ref('')
const serverError = ref('')

const nameOpen = computed(() => action.value?.type === 'create' || action.value?.type === 'rename')
const deleteTarget = computed(() => (action.value?.type === 'delete' ? action.value.group : null))
const renaming = computed(() => (action.value?.type === 'rename' ? action.value.group : null))

// 每次打开弹窗时用当前分组名初始化输入框
watch(
  action,
  (next) => {
    name.value = next?.type === 'rename' ? next.group.name : ''
    serverError.value = ''
  },
  { immediate: true },
)

const trimmed = computed(() => name.value.trim())
const tooLong = computed(() => trimmed.value.length > MAX_GROUP_NAME_LENGTH)
const unchanged = computed(() => renaming.value !== null && trimmed.value === renaming.value.name)
const canSubmit = computed(() => trimmed.value.length > 0 && !tooLong.value && !unchanged.value)

async function refresh(): Promise<void> {
  await Promise.all([
    queryClient.invalidateQueries({ queryKey: ['groups'] }),
    queryClient.invalidateQueries({ queryKey: ['followers'] }),
    queryClient.invalidateQueries({ queryKey: ['follower'] }),
  ])
}

const save = useMutation({
  mutationFn: () =>
    renaming.value
      ? api<Group>(`/api/groups/${renaming.value.tagId}`, { method: 'PATCH', body: { name: trimmed.value } })
      : api<Group>('/api/groups', { method: 'POST', body: { name: trimmed.value } }),
  onSuccess: async (group) => {
    const wasRename = renaming.value !== null
    action.value = null
    toast.success(wasRename ? `已重命名为「${group.name}」` : `已新建分组「${group.name}」`)
    if (!wasRename) emit('created', group)
    await refresh()
  },
  onError: (error) => {
    serverError.value = error.message
  },
})

const remove = useMutation({
  mutationFn: (group: Group) => api<void>(`/api/groups/${group.tagId}`, { method: 'DELETE' }),
  onSuccess: async (_, group) => {
    action.value = null
    toast.success(`已删除分组「${group.name}」`)
    emit('deleted', group)
    await refresh()
  },
  onError: (error) => toast.error('删除分组失败', { description: error.message }),
})

function submit(): void {
  if (canSubmit.value && !save.isPending.value) save.mutate()
}

function close(open: boolean): void {
  if (!open) action.value = null
}
</script>

<template>
  <Dialog :open="nameOpen" @update:open="close">
    <DialogContent class="sm:max-w-sm">
      <form class="contents" @submit.prevent="submit">
        <DialogHeader>
          <DialogTitle>{{ renaming ? '重命名分组' : '新建分组' }}</DialogTitle>
          <DialogDescription>
            {{ renaming ? '新名字会同步到 B 站。' : '分组会同时创建在 B 站账号里。' }}
          </DialogDescription>
        </DialogHeader>
        <div class="flex flex-col gap-1.5">
          <Input
            v-model="name"
            placeholder="分组名称"
            aria-label="分组名称"
            :aria-invalid="tooLong || !!serverError || undefined"
            class="h-9"
            autofocus
            @input="serverError = ''"
          />
          <div class="flex items-start justify-between gap-3 text-xs">
            <span v-if="serverError" class="text-destructive" role="alert">{{ serverError }}</span>
            <span v-else-if="tooLong" class="text-destructive">最多 {{ MAX_GROUP_NAME_LENGTH }} 个字</span>
            <span v-else class="text-muted-foreground">1–{{ MAX_GROUP_NAME_LENGTH }} 个字，不能和已有分组重名</span>
            <span :class="['shrink-0 tabular-nums', tooLong ? 'text-destructive' : 'text-muted-foreground']">
              {{ trimmed.length }}/{{ MAX_GROUP_NAME_LENGTH }}
            </span>
          </div>
        </div>
        <DialogFooter>
          <Button type="button" variant="outline" @click="close(false)">取消</Button>
          <Button type="submit" :disabled="!canSubmit || save.isPending.value">
            {{ save.isPending.value ? '保存中…' : renaming ? '保存' : '新建分组' }}
          </Button>
        </DialogFooter>
      </form>
    </DialogContent>
  </Dialog>

  <AlertDialog :open="deleteTarget !== null" @update:open="close">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>删除分组「{{ deleteTarget?.name }}」？</AlertDialogTitle>
        <AlertDialogDescription>
          组内的人会回到默认分组，不会取关。B 站上的这个分组也会一起删除。
        </AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel>取消</AlertDialogCancel>
        <Button
          variant="destructive"
          :disabled="remove.isPending.value"
          @click="deleteTarget && remove.mutate(deleteTarget)"
        >
          {{ remove.isPending.value ? '删除中…' : '删除分组' }}
        </Button>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
