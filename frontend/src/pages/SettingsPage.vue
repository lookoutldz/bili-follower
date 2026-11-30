<script setup lang="ts">
import { MonitorIcon, MoonIcon, SunIcon } from '@lucide/vue'
import { useMutation, useQueryClient } from '@tanstack/vue-query'
import { toast } from 'vue-sonner'
import { useRouter } from 'vue-router'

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
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { useMe } from '@/composables/useMe'
import { useTheme, type ThemeMode } from '@/composables/useTheme'
import { api } from '@/lib/api'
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
  </div>
</template>
