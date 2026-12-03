<script setup lang="ts">
import { DownloadIcon, MonitorIcon, MoonIcon, PowerIcon, SunIcon, UploadIcon } from '@lucide/vue'
import { useMutation, useQueryClient } from '@tanstack/vue-query'
import { reactive, ref, watch } from 'vue'
import { toast } from 'vue-sonner'
import { useRouter } from 'vue-router'

import ImportDialog from '@/components/ImportDialog.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Skeleton } from '@/components/ui/skeleton'
import { fetchUiKind, useAppInfo } from '@/composables/useAppInfo'
import { useAppSettings } from '@/composables/useAppSettings'
import { useMe } from '@/composables/useMe'
import { useTheme, type ThemeMode } from '@/composables/useTheme'
import { api } from '@/lib/api'
import { exportFollowings } from '@/lib/exportFollowings'
import type { AppSettings } from '@/lib/types'
import { cn } from '@/lib/utils'

const router = useRouter()
const queryClient = useQueryClient()
const { data: me } = useMe()
const { mode, setMode } = useTheme()

const themes: { value: ThemeMode; label: string; icon: typeof SunIcon }[] = [
  { value: 'system', label: '跟随系统', icon: MonitorIcon },
  { value: 'light', label: '浅色', icon: SunIcon },
  { value: 'dark', label: '深色', icon: MoonIcon },
]

const logout = useMutation({
  mutationFn: () => api<void>('/api/auth/logout', { method: 'POST' }),
  onSuccess: async () => {
    queryClient.clear()
    await router.push('/login')
  },
  onError: (error) => toast.error(error.message),
})

const quit = useMutation({
  mutationFn: () => api<void>('/api/app:quit', { method: 'POST' }),
  onSuccess: async () => {
    queryClient.clear()
    await router.replace('/stopped')
  },
  onError: (error) => toast.error('退出失败', { description: error.message }),
})

// ---- 后台任务设置：每张卡片单独保存，只提交自己的字段 ----
type Key = keyof AppSettings

interface Field {
  key: Key
  label: string
  unit: string
  min: number
  max?: number
}

interface Section {
  id: string
  title: string
  description: string
  fields: Field[]
  /** 与后端一致的跨字段规则，返回错误文案。 */
  check?: (d: Record<Key, number>) => string | null
}

const sections: Section[] = [
  {
    id: 'pace',
    title: '请求节奏',
    description: '后台任务每两次请求之间随机等待的秒数，最短不少于 2 秒。间隔越长越不容易触发风控。',
    fields: [
      { key: 'normalPaceMinSeconds', label: '正常节奏 · 最短', unit: '秒', min: 2 },
      { key: 'normalPaceMaxSeconds', label: '正常节奏 · 最长', unit: '秒', min: 2 },
      { key: 'nightPaceMinSeconds', label: '夜间慢速 · 最短', unit: '秒', min: 2 },
      { key: 'nightPaceMaxSeconds', label: '夜间慢速 · 最长', unit: '秒', min: 2 },
    ],
    check: (d) =>
      d.normalPaceMinSeconds > d.normalPaceMaxSeconds
        ? '正常节奏的最短间隔不能大于最长间隔'
        : d.nightPaceMinSeconds > d.nightPaceMaxSeconds
          ? '夜间慢速的最短间隔不能大于最长间隔'
          : null,
  },
  {
    id: 'feed',
    title: '动态回溯',
    description: '从关注动态获取视频时往回翻多少天。这段时间里没发过视频的人会标记为长期未更新。',
    fields: [{ key: 'feedLookbackDays', label: '回溯天数', unit: '天', min: 1, max: 730 }],
  },
  {
    id: 'cap',
    title: '单次上限',
    description: '一次取关或导入关注任务最多处理的人数，超出的部分留到下次。',
    fields: [{ key: 'relationWriteCap', label: '单次取关 / 关注上限', unit: '人', min: 1, max: 500 }],
  },
  {
    id: 'cooldown',
    title: '风控冷却',
    description: '触发 B 站风控后暂停所有请求。连续触发时冷却时长翻倍，直到最长时长；达到停止次数后需要手动恢复。',
    fields: [
      { key: 'cooldownBaseMinutes', label: '首次冷却', unit: '分钟', min: 10 },
      { key: 'cooldownMaxMinutes', label: '最长冷却', unit: '分钟', min: 10 },
      { key: 'maxConsecutiveHits', label: '连续触发几次后停止', unit: '次', min: 1, max: 10 },
    ],
    check: (d) => (d.cooldownBaseMinutes > d.cooldownMaxMinutes ? '首次冷却不能大于最长冷却' : null),
  },
]

const settings = useAppSettings()
const draft = reactive({} as Record<Key, number>)
const saving = ref<string | null>(null)

function rangeHint(field: Field): string {
  return field.max === undefined ? `至少 ${field.min}` : `${field.min}–${field.max}`
}

function fieldError(field: Field): string | null {
  const value = draft[field.key]
  if (value === undefined) return null
  if (!Number.isInteger(value)) return `${field.label}需要填整数`
  if (value < field.min || (field.max !== undefined && value > field.max)) {
    return `${field.label}的范围是 ${rangeHint(field)}`
  }
  return null
}

function sectionError(section: Section): string | null {
  for (const field of section.fields) {
    const error = fieldError(field)
    if (error) return error
  }
  return section.check?.(draft) ?? null
}

function isDirty(section: Section): boolean {
  const saved = settings.data.value
  return !!saved && section.fields.some((f) => draft[f.key] !== saved[f.key])
}

// 设置加载或更新后，同步没有在编辑的卡片；正在编辑的卡片保留输入
watch(
  () => settings.data.value,
  (saved) => {
    if (!saved) return
    for (const section of sections) {
      if (draft[section.fields[0].key] !== undefined && isDirty(section)) continue
      for (const f of section.fields) draft[f.key] = saved[f.key]
    }
  },
  { immediate: true },
)

function displayValue(key: Key): string | number {
  const value = draft[key]
  return value === undefined || Number.isNaN(value) ? '' : value
}

function setValue(key: Key, value: string | number): void {
  draft[key] = value === '' ? Number.NaN : Number(value)
}

const save = useMutation({
  mutationFn: (section: Section) => {
    const body = { ...settings.data.value } as AppSettings
    for (const f of section.fields) body[f.key] = draft[f.key]
    return api<AppSettings>('/api/settings', { method: 'PUT', body })
  },
  onMutate: (section) => {
    saving.value = section.id
  },
  onSuccess: (saved, section) => {
    for (const f of section.fields) draft[f.key] = saved[f.key]
    queryClient.setQueryData(['settings'], saved)
    toast.success(`「${section.title}」已保存`)
  },
  onError: (error) => toast.error('保存失败', { description: error.message }),
  onSettled: () => {
    saving.value = null
  },
})

// ---- 导入导出 ----
const importOpen = ref(false)

// 提前取界面形态，导出时通常已在缓存里。
useAppInfo()
const exporting = useMutation({
  // 导出方式取决于界面形态，必须用真实值：窗口里走浏览器下载会什么也得不到。
  mutationFn: async () => exportFollowings(await fetchUiKind(queryClient)),
  onSuccess: (outcome) => {
    if (outcome.kind === 'downloaded') toast.success(`已导出 ${outcome.filename}`)
    else if (outcome.kind === 'saved') toast.success(`已导出到 ${outcome.path}`)
  },
  onError: (error) => toast.error('导出失败', { description: error.message }),
})
</script>

<template>
  <div class="mx-auto flex max-w-2xl flex-col gap-6">
    <h1 class="text-2xl font-semibold tracking-tight">设置</h1>

    <Card>
      <CardHeader>
        <CardTitle>账号</CardTitle>
        <CardDescription>当前登录的 B 站账号</CardDescription>
      </CardHeader>
      <CardContent class="flex items-center gap-4">
        <UserAvatar :face="me?.face" :name="me?.uname" class="size-14" />
        <div class="min-w-0 flex-1">
          <div class="truncate text-base font-medium">{{ me?.uname ?? '加载中…' }}</div>
          <div v-if="me" class="text-sm text-muted-foreground">UID {{ me.mid }}</div>
        </div>
        <AlertDialog>
          <AlertDialogTrigger as-child>
            <Button variant="outline" :disabled="!me">退出登录</Button>
          </AlertDialogTrigger>
          <AlertDialogContent>
            <AlertDialogHeader>
              <AlertDialogTitle>确定退出登录？</AlertDialogTitle>
              <AlertDialogDescription>
                退出后需要重新扫码登录，本地已同步的数据会保留。
              </AlertDialogDescription>
            </AlertDialogHeader>
            <AlertDialogFooter>
              <AlertDialogCancel>取消</AlertDialogCancel>
              <AlertDialogAction @click="logout.mutate()">退出登录</AlertDialogAction>
            </AlertDialogFooter>
          </AlertDialogContent>
        </AlertDialog>
      </CardContent>
    </Card>

    <Card>
      <CardHeader>
        <CardTitle>外观</CardTitle>
        <CardDescription>选择界面主题</CardDescription>
      </CardHeader>
      <CardContent>
        <div class="grid grid-cols-3 gap-3" role="radiogroup" aria-label="主题">
          <button
            v-for="t in themes"
            :key="t.value"
            type="button"
            role="radio"
            :aria-checked="mode === t.value"
            :class="
              cn(
                'flex flex-col items-center gap-2 rounded-xl border bg-background px-3 py-4 text-sm font-medium text-muted-foreground transition-colors hover:bg-muted',
                mode === t.value &&
                  'border-primary bg-accent text-accent-foreground hover:bg-accent',
              )
            "
            @click="setMode(t.value)"
          >
            <component :is="t.icon" class="size-5" />
            {{ t.label }}
          </button>
        </div>
      </CardContent>
    </Card>

    <Card>
      <CardHeader>
        <CardTitle>程序</CardTitle>
        <CardDescription class="leading-5">
          关闭 bili-follower 的后台服务。正在进行的任务会在下次打开应用后接着进行。
        </CardDescription>
      </CardHeader>
      <CardContent>
        <AlertDialog>
          <AlertDialogTrigger as-child>
            <Button variant="outline" :disabled="quit.isPending.value">
              <PowerIcon />
              {{ quit.isPending.value ? '正在退出…' : '退出程序' }}
            </Button>
          </AlertDialogTrigger>
          <AlertDialogContent>
            <AlertDialogHeader>
              <AlertDialogTitle>确定退出 bili-follower？</AlertDialogTitle>
              <AlertDialogDescription>
                退出后这个页面将无法使用，需要重新打开应用。登录状态和本地数据都会保留。
              </AlertDialogDescription>
            </AlertDialogHeader>
            <AlertDialogFooter>
              <AlertDialogCancel>取消</AlertDialogCancel>
              <AlertDialogAction @click="quit.mutate()">退出程序</AlertDialogAction>
            </AlertDialogFooter>
          </AlertDialogContent>
        </AlertDialog>
      </CardContent>
    </Card>

    <div class="mt-2 flex flex-col gap-1">
      <h2 class="text-base font-semibold tracking-tight">后台任务</h2>
      <p class="text-sm text-muted-foreground">取关、导入、获取视频等任务的节奏与风控策略。改动对之后的请求生效。</p>
    </div>

    <Card v-for="section in sections" :key="section.id">
      <CardHeader>
        <CardTitle>{{ section.title }}</CardTitle>
        <CardDescription class="leading-5">{{ section.description }}</CardDescription>
      </CardHeader>
      <CardContent>
        <div v-if="settings.isLoading.value" class="grid gap-4 sm:grid-cols-2">
          <Skeleton v-for="f in section.fields" :key="f.key" class="h-[60px] rounded-lg" />
        </div>
        <p v-else-if="settings.isError.value" class="text-sm text-destructive">
          设置没有加载出来：{{ settings.error.value?.message }}
        </p>
        <div v-else class="grid gap-x-4 gap-y-3.5 sm:grid-cols-2">
          <label v-for="field in section.fields" :key="field.key" class="flex flex-col gap-1.5">
            <span class="text-[13px] font-medium">{{ field.label }}</span>
            <span class="relative">
              <Input
                type="number"
                inputmode="numeric"
                :min="field.min"
                :max="field.max"
                step="1"
                :model-value="displayValue(field.key)"
                :aria-invalid="fieldError(field) !== null"
                class="h-9 rounded-lg pr-12 tabular-nums [appearance:textfield] [&::-webkit-inner-spin-button]:appearance-none"
                @update:model-value="(v) => setValue(field.key, v)"
              />
              <span class="pointer-events-none absolute inset-y-0 right-3 flex items-center text-xs text-muted-foreground">
                {{ field.unit }}
              </span>
            </span>
            <span class="text-xs text-muted-foreground tabular-nums">{{ rangeHint(field) }}</span>
          </label>
        </div>
      </CardContent>
      <CardFooter v-if="settings.data.value" class="gap-3">
        <p
          :class="cn('min-w-0 flex-1 text-[13px]', sectionError(section) ? 'text-destructive' : 'text-muted-foreground')"
          :role="sectionError(section) ? 'alert' : undefined"
        >
          {{ sectionError(section) ?? (isDirty(section) ? '有未保存的修改' : '') }}
        </p>
        <Button
          :disabled="!isDirty(section) || sectionError(section) !== null || saving !== null"
          :aria-busy="saving === section.id"
          @click="save.mutate(section)"
        >
          {{ saving === section.id ? '保存中…' : '保存' }}
        </Button>
      </CardFooter>
    </Card>

    <Card class="mb-4">
      <CardHeader>
        <CardTitle>数据</CardTitle>
        <CardDescription class="leading-5">
          把关注列表（含分组、签名与最近视频标题）导出为 JSON 文件；导入时可以从文件里挑选还没关注的人重新关注。
        </CardDescription>
      </CardHeader>
      <CardContent class="flex flex-wrap gap-2">
        <Button variant="outline" :disabled="exporting.isPending.value" @click="exporting.mutate()">
          <DownloadIcon />
          {{ exporting.isPending.value ? '正在导出…' : '导出' }}
        </Button>
        <Button variant="outline" @click="importOpen = true">
          <UploadIcon />
          导入
        </Button>
      </CardContent>
    </Card>

    <ImportDialog v-model:open="importOpen" />
  </div>
</template>
