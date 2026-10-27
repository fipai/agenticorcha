import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { Logomark } from '../components/Logomark'
import { useUserStore } from '../stores/userStore'

const LOCAL_ACCOUNT = { username: 'demo', password: 'demo123' }

export default function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const login = useUserStore((state) => state.login)
  const localMode = import.meta.env.DEV && import.meta.env.VITE_LOCAL_AUTH !== 'false'
  const [username, setUsername] = useState(LOCAL_ACCOUNT.username)
  const [password, setPassword] = useState(LOCAL_ACCOUNT.password)
  const [error, setError] = useState('')

  function submit(event) {
    event.preventDefault()
    if (username !== LOCAL_ACCOUNT.username || password !== LOCAL_ACCOUNT.password) {
      setError('本地账号或密码不正确')
      return
    }
    login({ id: 'local-demo-user', username: 'demo', name: '本地演示用户', email: 'demo@local.agenticorcha', tenantId: 'local-demo-tenant', platformRoles: ['platform_admin'], isAdmin: true })
    navigate(location.state?.from?.pathname || '/tasks', { replace: true })
  }

  if (!localMode) {
    const target = window.location.origin + '/'
    window.location.href = 'https://home.fipai.cn/login?redirect=' + encodeURIComponent(target)
    return <LoginShell><p className="text-slate-500">正在跳转到统一登录...</p></LoginShell>
  }

  return <LoginShell><form onSubmit={submit} className="mt-6 space-y-4 text-left"><div><label className="mb-1 block text-sm font-medium text-slate-700">本地账号</label><input value={username} onChange={(event) => setUsername(event.target.value)} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-brand-400" /></div><div><label className="mb-1 block text-sm font-medium text-slate-700">密码</label><input type="password" value={password} onChange={(event) => setPassword(event.target.value)} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-brand-400" /></div>{error && <div className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</div>}<button className="w-full rounded-lg bg-brand-500 py-2.5 text-sm font-medium text-white hover:bg-brand-600">进入本地演示环境</button><div className="rounded-lg bg-slate-50 px-3 py-2 text-xs text-slate-500">开发账号：<b>demo</b> / <b>demo123</b></div></form></LoginShell>
}

function LoginShell({ children }) { return <div className="flex min-h-screen items-center justify-center bg-slate-100 p-4"><div className="w-full max-w-md rounded-2xl bg-white p-8 text-center shadow-lg"><div className="mb-4 inline-flex"><Logomark size={64} animated glow /></div><h1 className="text-2xl font-bold tracking-tight text-ink-900">Agentic<span className="text-brand-500">Orcha</span></h1><p className="mt-2 text-sm text-slate-500">主动编排的任务执行平台</p>{children}</div></div> }
