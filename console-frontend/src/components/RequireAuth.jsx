import { useEffect } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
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
    const next = '/admin' + loc.pathname + loc.search + loc.hash
    const ret = encodeURIComponent(window.location.origin + next)
    return <Navigate to={`https://home.fipai.cn/login?redirect=${ret}`} replace />
  }
  return children
}
