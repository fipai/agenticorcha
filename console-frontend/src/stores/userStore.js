import { create } from 'zustand'
import { fetchMe } from '../services/api'

// 全局 user store — 4 个产品对齐模式(ops 也用类似 AuthContext).
// mount 时调 /api/v1/me, RequireAuth + Topbar 共享.
export const useUserStore = create((set) => ({
  user: null,
  loading: true,
  loadCurrentUser: async () => {
    set({ loading: true })
    try {
      const me = await fetchMe()
      set({ user: me, loading: false })
    } catch (e) {
      console.warn('[loadCurrentUser]', e)
      set({ user: null, loading: false })
    }
  },
  setUser: (u) => set({ user: u }),
}))
