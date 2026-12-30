import { useLocation, useNavigate } from 'react-router-dom'
import { Logomark } from '../components/Logomark'
import { useUserStore } from '../stores/userStore'
import { inIframe, isEmbedded, loginUrl } from '../app/embed'

export default function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const login = useUserStore((state) => state.login)
  // 生产环境没有本地账号 —— 真实登录统一在 home.fipai.cn。
  // 这段本地 mock 只在 vite dev 下存在,打包时 import.meta.env.DEV 被置为 false,
  // 整段被摇掉,生产包里不会出现任何本地凭据。
  const localMode = import.meta.env.DEV && import.meta.env.VITE_LOCAL_AUTH !== 'false'

  // 被嵌在 iframe 里时不能顶层跳登录：sandbox 没给 allow-top-navigation，
  // 自动跳转会静默失败，人就卡在一个永远转不走的框里。
  if (!localMode && isEmbedded() && inIframe()) {
    return (
      <LoginShell>
        <p className="text-slate-500">当前会话已失效，请重新登录。</p>
        <a
          className="mt-4 inline-block text-sm text-brand-600 underline"
          href={loginUrl(window.location.href)}
          target="_blank"
          rel="noreferrer"
        >
          在新窗口登录
        </a>
      </LoginShell>
    )
  }

  if (!localMode) {
    const target = window.location.origin + '/'
    window.location.href = loginUrl(target)
    return <LoginShell><p className="text-slate-500">正在跳转到统一登录...</p></LoginShell>
  }

  function enterLocal() {
    login({
      id: 'local-demo-user',
      username: 'local',
      name: '本地开发用户',
      email: '',
      tenantId: 'local-dev-tenant',
      platformRoles: ['platform_admin'],
      isAdmin: true,
    })
    navigate(location.state?.from?.pathname || '/tasks', { replace: true })
  }

  return (
    <LoginShell>
      <button
        onClick={enterLocal}
        className="mt-6 w-full rounded-lg bg-brand-500 py-2.5 text-sm font-medium text-white hover:bg-brand-600"
      >
        进入本地开发环境
      </button>
      <p className="mt-3 rounded-lg bg-slate-50 px-3 py-2 text-xs text-slate-500">
        仅本地开发模式可用,不连接真实后端、不代表任何真实身份。
      </p>
    </LoginShell>
  )
}

function LoginShell({ children }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-100 p-4">
      <div className="w-full max-w-md rounded-2xl bg-white p-8 text-center shadow-lg">
        <div className="mb-4 inline-flex"><Logomark size={64} animated glow /></div>
        <h1 className="text-2xl font-bold tracking-tight text-ink-900">Agentic<span className="text-brand-500">Orcha</span></h1>
        <p className="mt-2 text-sm text-slate-500">主动编排的任务执行平台</p>
        {children}
      </div>
    </div>
  )
}
