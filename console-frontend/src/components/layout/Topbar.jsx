import { useState, useRef, useEffect } from 'react'
import { useUserStore } from '../../stores/userStore'

const initial = (s) => (s || '?').trim().charAt(0).toUpperCase() || '?'

export default function Topbar() {
  const user = useUserStore((s) => s.user)
  const [open, setOpen] = useState(false)
  const ref = useRef(null)

  useEffect(() => {
    if (!open) return
    const onClick = (e) => { if (ref.current && !ref.current.contains(e.target)) setOpen(false) }
    document.addEventListener('click', onClick)
    return () => document.removeEventListener('click', onClick)
  }, [open])

  async function logout() {
    try {
      await fetch('https://account.fipai.cn/api/auth/logout/', {
        method: 'POST', credentials: 'include',
      })
    } catch (_) {}
    window.location.href = 'https://home.fipai.cn/login'
  }

  if (!user) return null
  const display = user.display_name || user.name || user.username || '用户'
  const email = user.email || ''

  return (
    <header className="h-16 bg-white border-b border-slate-200 px-6 flex items-center justify-between flex-shrink-0">
      <div className="flex items-center gap-3">
        <img
          src={`${import.meta.env.BASE_URL}branding/agenticorcha-logomark.svg`}
          alt=""
          width={32}
          height={32}
          className="w-8 h-8 rounded-lg"
        />
        <span className="text-lg font-semibold tracking-tight">AgenticOrcha</span>
        <span className="text-xs bg-brand-50 text-brand-700 border border-brand-100 px-2 py-0.5 rounded font-semibold">Console</span>
      </div>
      <div className="flex items-center gap-3" ref={ref}>
        <button className="w-9 h-9 rounded-lg text-slate-500 hover:bg-slate-100 grid place-items-center" aria-label="搜索">
          <i className="fa-solid fa-search" />
        </button>
        <button className="w-9 h-9 rounded-lg text-slate-500 hover:bg-slate-100 grid place-items-center relative" aria-label="通知">
          <i className="fa-solid fa-bell" />
          <span className="absolute -top-0.5 -right-0.5 bg-brand-500 text-white text-[10px] font-bold w-[18px] h-[18px] rounded-full grid place-items-center">3</span>
        </button>
        <button
          onClick={() => setOpen((v) => !v)}
          className="w-9 h-9 rounded-full bg-slate-100 text-slate-600 font-semibold text-xs grid place-items-center hover:bg-slate-200"
          title={display + (email ? ' · ' + email : '')}
        >
          {initial(display)}
        </button>
        {open && (
          <div
            className="absolute top-14 right-6 bg-white border border-slate-200 rounded-lg shadow-lg p-3 min-w-[220px] z-50 text-sm text-slate-800"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="font-semibold">{display}</div>
            {email && <div className="text-slate-500 text-xs mt-0.5">{email}</div>}
            <div className="text-slate-400 text-[10px] mt-0.5">tenant: {user.tenant_id || '-'}</div>
            <hr className="my-2 border-slate-100" />
            <a href="https://home.fipai.cn" className="block py-1 hover:text-brand-700">个人主页</a>
            <a href="https://account.fipai.cn/api/auth/profile/" target="_blank" rel="noopener" className="block py-1 hover:text-brand-700">账号设置</a>
            <button onClick={logout} className="block w-full text-left py-1 text-red-600 hover:text-red-700">退出登录</button>
          </div>
        )}
      </div>
    </header>
  )
}
