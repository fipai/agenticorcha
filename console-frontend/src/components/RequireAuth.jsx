import { useEffect } from 'react'
import { useLocation } from 'react-router-dom'
import { useUserStore } from '../stores/userStore'

export default function RequireAuth({ children }) {
  const { user, loading, loadCurrentUser } = useUserStore()
  const loc = useLocation()

  useEffect(() => {
    if (loading && !user) loadCurrentUser()
  }, [loading, user, loadCurrentUser])

  if (loading) {
    return (
      <div className="h-screen flex items-center justify-center bg-slate-50">
        <div className="flex items-center gap-3 text-slate-400">
          <div className="w-5 h-5 rounded-full border-2 border-slate-200 border-t-brand-500 animate-spin" />
          <span className="text-sm">正在验证身份...</span>
        </div>
      </div>
    )
  }
  if (!user) {
    // 注意: 跨域跳转不能用 <Navigate>(react-router 把它当相对路径,
    // "https:" 会被编码成路径段, 导致 /admin/https:/home.fipai.cn/... 这种
    // 递归死链)。必须用 window.location.href 让浏览器原生跳。
    const ret = encodeURIComponent(
      window.location.origin + loc.pathname + loc.search + loc.hash,
    )
    window.location.href = `https://home.fipai.cn/login?redirect=${ret}`
    return (
      <div className="h-screen flex items-center justify-center bg-slate-50">
        <div className="text-sm text-slate-400">未登录,正在跳转登录页…</div>
      </div>
    )
  }
  return children
}
