import { create } from 'zustand'
import { fetchCurrentUser } from '../services/apiService'

/**
 * 用户身份 store — Phase 5 改造
 *
 * 真实身份来自 07Account JWT(浏览器自动带 fip_access_token cookie,
 * 后端 _AuthMiddleware 把 cookie 注入 Authorization header,
 * /api/v1/me 从 JWT claim 读 name/email/avatar_url)。
 *
 * - mount 时调 loadCurrentUser() 拉真实身份(替代老 mock 张三)
 * - 失败时 user=null, isLoggedIn=false(由 RequireAuth 拦截去统一登录)
 * - 不再 persist(localStorage 不应缓存身份,跨子域 cookie 才是 SSO 来源)
 */
export const useUserStore = create((set) => ({
  user: null,
  // 初始 loading=true:避免 RequireAuth 首次渲染就看到 isLoggedIn=false
  // 立即跳 /login,把 /api/v1/me 的 fetch 短路掉。App.jsx mount → loadCurrentUser()
  // 拉真实身份;成功 → isLoggedIn=true,失败 → isLoggedIn=false 才让 RequireAuth 决定。
  isLoggedIn: false,
  loading: true,
  error: null,

  /**
   * 拉真实身份。Topbar/Sidebar 在 mount 时调一次。
   * 成功 → set user + isLoggedIn + 清 stale mock token;失败 → clear(保持匿名态)
   */
  loadCurrentUser: async () => {
    set({ loading: true, error: null })
    if (import.meta.env.DEV && import.meta.env.VITE_LOCAL_AUTH !== 'false') {
      try {
        const localUser = JSON.parse(localStorage.getItem('agenticorcha_local_user') || 'null')
        if (localUser?.id) {
          set({ user: localUser, isLoggedIn: true, loading: false, error: null })
          return
        }
      } catch {}
      set({ user: null, isLoggedIn: false, loading: false, error: null })
      return
    }
    const u = await fetchCurrentUser()
    if (u && u.id && u.id !== '0') {
      // Phase 5.B 顺手清掉老 mock localStorage — 现在 /api/v1/me 用真 JWT,
      // 旧 agenticorcha_auth_token 留着只会污染 Authorization (Bearer mock_xxx)
      try {
        localStorage.removeItem('agenticorcha_auth_token')
        localStorage.removeItem('agenticorcha_auth_user')
      } catch {}
      set({ user: u, isLoggedIn: true, loading: false, error: null })
    } else {
      set({ user: null, isLoggedIn: false, loading: false, error: null })
    }
  },

  /**
   * 兼容接口:LoginPage 老路径调 login(userData) 直接 set。
   * Phase 5 后真实登录已统一到 home.fipai.cn/login,此路径一般不走。
   */
  login: (userData) => {
    if (import.meta.env.DEV && import.meta.env.VITE_LOCAL_AUTH !== 'false') {
      try { localStorage.setItem('agenticorcha_local_user', JSON.stringify(userData)) } catch {}
    }
    set({ user: userData, isLoggedIn: true, error: null })
  },

  /**
   * 登出 — 清本地 store + 通知 07Account 清 cookie(下一次访问统一登录页)
   */
  logout: () => {
    set({ user: null, isLoggedIn: false, error: null })
    try { localStorage.removeItem('agenticorcha_local_user') } catch {}
    if (import.meta.env.DEV && import.meta.env.VITE_LOCAL_AUTH !== 'false') return
    try {
      fetch('https://account.fipai.cn/api/auth/logout/', {
        method: 'POST',
        credentials: 'include',
      })
    } catch (e) {
      console.warn('[userStore.logout] remote logout failed', e)
    }
  },

  /**
   * 局部更新 user 字段(老 API,保留)
   */
  updateUser: (updates) => {
    set((state) => ({
      user: state.user ? { ...state.user, ...updates } : null,
    }))
  },
}))
