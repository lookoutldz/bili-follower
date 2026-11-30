<script setup lang="ts">
import { FileJsonIcon, LoaderCircleIcon, UploadIcon } from '@lucide/vue'
import { useMutation } from '@tanstack/vue-query'
import { computed, ref, watch } from 'vue'

import StartJobDialog from '@/components/StartJobDialog.vue'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { useAppSettings } from '@/composables/useAppSettings'
import { api } from '@/lib/api'
import type { ImportPreview, Job, JobPace } from '@/lib/types'
import { cn } from '@/lib/utils'

// 导入关注：选文件 → 预览并勾选 → 确认节奏后创建 FOLLOW_IMPORT 任务。
const open = defineModel<boolean>('open', { required: true })

const MAX_FILE_BYTES = 5 * 1024 * 1024
const MAX_PER_JOB = 500

const settings = useAppSettings()
const preview = ref<ImportPreview | null>(null)
const fileName = ref('')
const fileError = ref('')
const selected = ref(new Set<number>())
const confirming = ref(false)
const dragOver = ref(false)

const upload = useMutation({
  mutationFn: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return api<ImportPreview>('/api/import/preview', { method: 'POST', body: form })
  },
  onSuccess: (result) => {
    preview.value = result
    selected.value = new Set(result.items.filter((i) => !i.alreadyFollowing).map((i) => i.mid))
  },
  onError: (error) => {
    fileError.value = error.message
  },
})

function choose(file: File | undefined): void {
  if (!file || upload.isPending.value) return
  fileName.value = file.name
  fileError.value = ''
  if (file.size > MAX_FILE_BYTES) {
    fileError.value = '文件过大（最大 5 MB）'
    return
  }
  upload.mutate(file)
}

function onInput(event: Event): void {
  const target = event.target as HTMLInputElement
  choose(target.files?.[0])
  target.value = ''
}

function onDrop(event: DragEvent): void {
  dragOver.value = false
  choose(event.dataTransfer?.files[0])
}

const followable = computed(() => preview.value?.items.filter((i) => !i.alreadyFollowing) ?? [])
const selectedCount = computed(() => selected.value.size)
const allSelected = computed(() => followable.value.length > 0 && selectedCount.value === followable.value.length)
const tooMany = computed(() => selectedCount.value > MAX_PER_JOB)
const cap = computed(() => settings.data.value?.relationWriteCap ?? null)
const followCount = computed(() => (cap.value === null ? selectedCount.value : Math.min(selectedCount.value, cap.value)))

function toggle(mid: number): void {
  const next = new Set(selected.value)
  if (!next.delete(mid)) next.add(mid)
  selected.value = next
}

function toggleAll(): void {
  selected.value = allSelected.value ? new Set() : new Set(followable.value.map((i) => i.mid))
}

function reset(): void {
  preview.value = null
  fileName.value = ''
  fileError.value = ''
  selected.value = new Set()
  confirming.value = false
  upload.reset()
}

// 每次打开都从选文件开始；关闭时不清空，避免关闭动画里内容跳变
watch(open, (value) => {
  if (value) reset()
})

function onOpenChange(value: boolean): void {
  if (!value) open.value = false
}

function follow(pace: JobPace): Promise<Job> {
  return api<Job>('/api/jobs', {
    method: 'POST',
    body: { type: 'FOLLOW_IMPORT', pace, params: { mids: [...selected.value] } },
  })
}

function onStarted(): void {
  open.value = false
}
</script>

<template>
  <!-- 确认节奏时先隐藏本弹窗，取消后回到预览，勾选保留 -->
  <Dialog :open="open && !confirming" @update:open="onOpenChange">
    <DialogContent class="gap-5 sm:max-w-lg">
      <DialogHeader>
        <DialogTitle class="text-base">导入关注</DialogTitle>
        <DialogDescription class="leading-6">
          <template v-if="!preview">
            选择从本工具导出的 JSON 文件，或旧版 Python 工具导出的关注列表。这一步只预览，不会改动你的账号。
          </template>
          <template v-else>
            <span class="inline-flex items-center gap-1 font-medium text-foreground">
              <FileJsonIcon class="size-3.5 text-muted-foreground" />{{ fileName }}
            </span>
            ：共 <span class="tabular-nums">{{ preview.total }}</span> 人，其中
            <span class="tabular-nums">{{ preview.alreadyFollowing }}</span> 人已经关注。
          </template>
        </DialogDescription>
      </DialogHeader>

      <template v-if="!preview">
        <label
          :class="
            cn(
              'flex cursor-pointer flex-col items-center gap-2 rounded-2xl border-[1.5px] border-dashed px-6 py-10 text-center transition-colors hover:border-primary/50 hover:bg-accent/40',
              'has-focus-visible:ring-3 has-focus-visible:ring-ring/40',
              dragOver && 'border-primary bg-accent/60',
              upload.isPending.value && 'pointer-events-none opacity-70',
            )
          "
          @dragover.prevent="dragOver = true"
          @dragleave="dragOver = false"
          @drop.prevent="onDrop"
        >
          <span class="flex size-11 items-center justify-center rounded-2xl bg-accent text-primary">
            <LoaderCircleIcon v-if="upload.isPending.value" class="size-5 animate-spin" />
            <UploadIcon v-else class="size-5" />
          </span>
          <span class="text-sm font-medium">
            {{ upload.isPending.value ? `正在读取 ${fileName}…` : '点击选择文件，或拖到这里' }}
          </span>
          <span class="text-xs text-muted-foreground">JSON 文件，最大 5 MB</span>
          <input
            type="file"
            accept=".json,application/json"
            class="sr-only"
            :disabled="upload.isPending.value"
            @change="onInput"
          />
        </label>
        <p v-if="fileError" role="alert" class="-mt-2 rounded-lg bg-destructive/10 px-3 py-2 text-[13px] text-destructive">
          {{ fileName ? `${fileName}：` : '' }}{{ fileError }}
        </p>
      </template>

      <template v-else>
        <div class="-mt-1 flex flex-col overflow-hidden rounded-xl border">
          <label
            class="flex cursor-pointer items-center gap-3 border-b bg-muted/50 px-3.5 py-2.5 text-[13px] font-medium"
            :class="followable.length === 0 && 'pointer-events-none opacity-60'"
          >
            <input
              type="checkbox"
              class="size-4 accent-primary"
              :checked="allSelected"
              :indeterminate.prop="selectedCount > 0 && !allSelected"
              :disabled="followable.length === 0"
              @change="toggleAll"
            />
            <span class="flex-1">全选未关注的人</span>
            <span class="text-xs font-normal text-muted-foreground tabular-nums">
              已选 {{ selectedCount }} / {{ followable.length }}
            </span>
          </label>
          <ul class="max-h-72 overflow-y-auto py-1" aria-label="导入预览">
            <li v-for="item in preview.items" :key="item.mid" class="[content-visibility:auto] [contain-intrinsic-size:auto_40px]">
              <label
                :class="
                  cn(
                    'flex h-10 items-center gap-3 px-3.5 text-sm',
                    item.alreadyFollowing ? 'text-muted-foreground' : 'cursor-pointer hover:bg-muted/60',
                  )
                "
              >
                <input
                  type="checkbox"
                  class="size-4 accent-primary"
                  :checked="item.alreadyFollowing || selected.has(item.mid)"
                  :disabled="item.alreadyFollowing"
                  @change="toggle(item.mid)"
                />
                <span class="min-w-0 flex-1 truncate">{{ item.uname || '（无昵称）' }}</span>
                <span v-if="item.alreadyFollowing" class="rounded-md bg-muted px-1.5 py-0.5 text-[11px]">已关注</span>
                <span class="w-24 shrink-0 text-right text-xs text-muted-foreground tabular-nums">{{ item.mid }}</span>
              </label>
            </li>
          </ul>
        </div>
        <p v-if="followable.length === 0" class="-mt-2 text-[13px] text-muted-foreground">文件里的人你都已经关注了。</p>
        <p v-else-if="tooMany" role="alert" class="-mt-2 text-[13px] text-destructive">
          一次最多 500 人，请减少勾选（当前 {{ selectedCount }} 人）。
        </p>
      </template>

      <DialogFooter class="sm:items-center">
        <Button v-if="preview" variant="ghost" class="sm:mr-auto" @click="reset">重新选择文件</Button>
        <Button variant="outline" @click="onOpenChange(false)">取消</Button>
        <Button v-if="preview" :disabled="selectedCount === 0 || tooMany" @click="confirming = true">
          关注选中的 {{ selectedCount }} 人
        </Button>
      </DialogFooter>
    </DialogContent>
  </Dialog>

  <StartJobDialog
    v-model:open="confirming"
    title="导入关注"
    :count="followCount"
    :run="follow"
    confirm-text="开始关注"
    @started="onStarted"
  >
    将关注 <strong class="font-semibold text-foreground tabular-nums">{{ followCount }}</strong> 人<template
      v-if="cap !== null && selectedCount > cap"
      >（本次上限 <span class="tabular-nums">{{ cap }}</span> 人，其余的可以下次再导入）</template
    >，此操作会立即修改你的 B 站账号。
  </StartJobDialog>
</template>
