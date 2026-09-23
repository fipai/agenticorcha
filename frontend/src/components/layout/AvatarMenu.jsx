import { useEffect, useRef, useState } from 'react'
import { fetchCurrentUser } from '../../services/apiService'

function pickInitial(name) {
  const s = (name || '').trim()
  return s ? s[0] : '?'
}

async function logout() {
  try {
    await fetch('https://account.fipai.cn/api/auth/logout/', {
      method: 'POST',
      credentials: 'include',
    })
  } catch (e) {
    console.warn('[logout]', e)
  }
  window.location.href = 'https://home.fipai.cn/login'
}

export default function AvatarMenu() {
  const [open, setOpen] = useState(false)
  const [user, setUser] = useState(null)
  const ref = useRef(null)

  useEffect(() => {
    let cancelled = false
    // Phase 5 (Plan B): _AuthMiddleware 已在 Phase 5.A 加 cookie→header,
    // 这里直接调 /api/v1/me, 浏览器自动带 fip_access_token cookie.
    // M6.6+: fetchCurrentUser 失败 fallback 返回空对象 {name:'', id:'', isAdmin:false},
    // 这里用 name && id 双判 — 匿名态视为未登录.
    fetchCurrentUser().then(u => {
      if (cancelled) return
      if (u && u.name && u.id) setUser(u)
      else setUser(null)
    })
    return () => { cancelled = true }
  }, [])

  useEffect(() => {
    if (!open) return
    const onClick = e => {
      if (ref.current && !ref.current.contains(e.target)) setOpen(false)
    }
    const onKey = e => { if (e.key === 'Escape') setOpen(false) }
    document.addEventListener('mousedown', onClick)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onClick)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  // 未登录态 — 引导到 home.fipai.cn/login, redirect 带回当前 URL。
  // home 只认 redirect 不认 next(实测 JS bundle 用 get("redirect"))。
  if (!user) {
    const loginHref = 'https://home.fipai.cn/login?redirect=' + encodeURIComponent(window.location.href)
    return (
      <a
        href={loginHref}
        data-testid="orcha-avatar-login"
        className="inline-flex items-center gap-2 px-2 py-1 rounded-md hover:bg-slate-100 text-slate-500 transition-colors"
      >
        <div className="w-8 h-8 rounded-full bg-gradient-to-br from-slate-400 to-slate-600 text-white inline-flex items-center justify-center font-semibold text-[13px]">
          ?
        </div>
        <span className="text-sm font-medium">登录</span>
      </a>
    )
  }

  const initial = pickInitial(user.name)
  return (
    <div className="relative" ref={ref} data-testid="orcha-avatar-menu">
      <button
        onClick={() => setOpen(o => !o)}
        aria-label="用户菜单"
        className="inline-flex items-center gap-2 px-1.5 py-1 rounded-md hover:bg-slate-100 transition-colors"
      >
        <div className="w-8 h-8 rounded-full bg-gradient-to-br from-indigo-500 to-purple-600 text-white inline-flex items-center justify-center font-semibold text-[13px]">
          {initial}
        </div>
        <span className="text-sm font-medium text-slate-800 hidden sm:inline">{user.name}</span>
        <i className={open ? 'fas fa-chevron-up text-xs text-slate-400' : 'fas fa-chevron-down text-xs text-slate-400'} />
      </button>

      {open && (
        <div className="absolute right-0 top-full mt-2 w-64 bg-white rounded-lg shadow-lg ring-1 ring-slate-200 py-1.5 overflow-hidden z-50">
          <div className="px-4 py-3 border-b border-slate-100">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-full bg-gradient-to-br from-indigo-500 to-purple-600 text-white inline-flex items-center justify-center font-semibold text-[14px]">
                {initial}
              </div>
              <div className="flex-1 min-w-0">
                <div className="text-sm font-semibold text-slate-900 truncate">{user.name}</div>
                <div className="text-xs text-slate-500 truncate">{user.email || '未提供邮箱'}</div>
              </div>
              <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-indigo-50 text-indigo-700 text-[10px] font-semibold">
                {user.isAdmin ? '管理员' : (user.platformRoles?.[0] || '成员')}
              </span>
            </div>
          </div>

          <div className="py-1">
            <button
              onClick={logout}
              className="w-full text-left flex items-center gap-3 px-3 py-2 hover:bg-slate-50 transition-colors group"
              data-testid="orcha-avatar-menu-logout"
            >
              <i className="fas fa-arrow-right text-slate-400 group-hover:text-slate-700 text-sm w-4" />
              <span className="text-sm text-slate-700">退出登录</span>
            </button>
          </div>
        </div>
      )}
    </div>
  )
}