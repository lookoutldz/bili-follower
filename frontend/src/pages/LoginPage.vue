<script setup lang="ts">
import { RefreshCwIcon } from '@lucide/vue'
import { useMutation, useQuery, useQueryClient } from '@tanstack/vue-query'
import QRCode from 'qrcode'
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { toast } from 'vue-sonner'

import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { api } from '@/lib/api'

type QrState = 'WAITING' | 'SCANNED' | 'EXPIRED' | 'CONFIRMED'
interface QrCodeResponse {
  url: string
  key: string
}
interface SyncResult {
  followers: number
  groups: number
  removed: number
  incomplete: boolean
}

const router = useRouter()
const queryClient = useQueryClient()

const qrImage = ref('')
const syncing = ref(false)
const syncFailed = ref(false)

const createQr = useMutation({
  mutationFn: () => api<QrCodeResponse>('/api/auth/qrcode', { method: 'POST' }),
  onSuccess: async (data) => {
    qrImage.value = await QRCode.toDataURL(data.url, { width: 360, margin: 0 })
  },
})

const key = computed(() => createQr.data.value?.key)

const status = useQuery({
  queryKey: computed(() => ['qr-state', key.value]),
  queryFn: () => api<{ state: QrState }>(`/api/auth/qrcode/${key.value}`),
  enabled: computed(() => !!key.value && !syncing.value),
  refetchInterval: (query) => {
    const state = query.state.data?.state
    return state === 'EXPIRED' || state === 'CONFIRMED' ? false : 2000
  },
  gcTime: 0,
  staleTime: 0,
  retry: false,
})

const state = computed<QrState>(() => status.data.value?.state ?? 'WAITING')
const expired = computed(() => state.value === 'EXPIRED')

const statusText = computed(() => {
  if (syncing.value) return '正在同步关注列表…'
  if (syncFailed.value) return '同步失败'
  switch (state.value) {
    case 'SCANNED':
      return '已扫码，请在手机上确认'
    case 'EXPIRED':
      return '二维码已过期'
    case 'CONFIRMED':
      return '登录成功'
    default:
      return '等待扫码'
  }
})

async function syncAndEnter(): Promise<void> {
  syncing.value = true
  syncFailed.value = false
  try {
    const result = await api<SyncResult>('/api/sync/followings', { method: 'POST' })
    if (result.incomplete) {
      toast.warning('同步不完整（B 站返回的数量少于总数），本次未删除任何本地数据')
    }
    await queryClient.invalidateQueries()
    await router.push('/')
  } catch (error) {
    syncFailed.value = true
    syncing.value = false
    toast.error(error instanceof Error ? error.message : '同步失败')
  }
}

watch(
  () => status.data.value?.state,
  (value) => {
    if (value === 'CONFIRMED' && !syncing.value) void syncAndEnter()
  },
)

function refresh(): void {
  qrImage.value = ''
  createQr.mutate()
}

onMounted(refresh)
</script>

<template>
  <div
    class="relative flex min-h-screen items-center justify-center overflow-hidden px-4 py-10"
  >
    <div
      class="pointer-events-none absolute inset-x-0 top-0 h-80 bg-gradient-to-b from-primary/15 to-transparent"
      aria-hidden="true"
    />
    <Card class="relative w-full max-w-sm shadow-lg shadow-primary/5">
      <CardContent class="flex flex-col items-center gap-6 px-8 py-4">
        <div class="flex flex-col items-center gap-2">
          <div
            class="flex size-12 items-center justify-center rounded-2xl bg-primary text-lg font-bold text-primary-foreground shadow-sm"
            aria-hidden="true"
          >
            bf
          </div>
          <h1 class="text-xl font-semibold tracking-tight">bili-follower</h1>
          <p class="text-sm text-muted-foreground">使用哔哩哔哩 App 扫码登录</p>
        </div>

        <div
          class="relative flex size-52 items-center justify-center rounded-2xl border bg-white p-3"
        >
          <img
            v-if="qrImage"
            :src="qrImage"
            alt="登录二维码"
            class="size-full transition-opacity"
            :class="expired ? 'opacity-10' : ''"
          />
          <div v-else-if="createQr.isError.value" class="px-4 text-center text-sm text-neutral-500">
            二维码获取失败
          </div>
          <div v-else class="size-full animate-pulse rounded-lg bg-neutral-100" />
          <div v-if="expired" class="absolute inset-0 flex items-center justify-center">
            <Button @click="refresh">
              <RefreshCwIcon />
              刷新
            </Button>
          </div>
        </div>

        <div class="flex min-h-12 flex-col items-center gap-2">
          <p
            class="text-sm font-medium"
            :class="state === 'SCANNED' || syncing ? 'text-primary' : 'text-muted-foreground'"
            aria-live="polite"
          >
            {{ statusText }}
          </p>
          <Button v-if="syncFailed" variant="outline" size="sm" @click="syncAndEnter">
            重试同步
          </Button>
          <Button v-else-if="createQr.isError.value" variant="outline" size="sm" @click="refresh">
            重新获取
          </Button>
        </div>
      </CardContent>
    </Card>
  </div>
</template>
