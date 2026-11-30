import { ref, type Ref } from 'vue'

export type ThemeMode = 'system' | 'light' | 'dark'

const STORAGE_KEY = 'bili-follower.theme'

function readStored(): ThemeMode {
  try {
    const value = localStorage.getItem(STORAGE_KEY)
    if (value === 'light' || value === 'dark' || value === 'system') return value
  } catch {
    // localStorage 不可用时回退为跟随系统
  }
  return 'system'
}

// 主题是整个应用共享的状态，所以放在模块级。
const mode = ref<ThemeMode>(readStored())
const media = window.matchMedia('(prefers-color-scheme: dark)')

function apply(): void {
  const dark = mode.value === 'dark' || (mode.value === 'system' && media.matches)
  document.documentElement.classList.toggle('dark', dark)
}

media.addEventListener('change', apply)
apply()

function setMode(next: ThemeMode): void {
  mode.value = next
  try {
    localStorage.setItem(STORAGE_KEY, next)
  } catch {
    // 忽略持久化失败
  }
  apply()
}

export function useTheme(): { mode: Ref<ThemeMode>; setMode: (m: ThemeMode) => void } {
  return { mode, setMode }
}
