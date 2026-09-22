import { useEffect } from 'react'
import { useLocation } from 'react-router-dom'
import { Logomark } from '../components/Logomark'

// Phase 5 (Plan B): 本地无登录页,跨子域 SSO 走 home.fipai.cn/login。
// mount 时跳过去,next 带 URL 路径让登录后跳回。
export default function LoginPage() {
  const location = useLocation()

  useEffect(() => {
    // home.fipai.cn/login 只认 ?redirect=<url>(从 JS bundle 读 query string 实测),
    // ?next=<url> 它会忽略,登录成功跳到 home 而非 orcha → 用户得手动再点 orcha,
    // 体感像死循环。统一改成 redirect。
    const target = location.pathname === '/login'
      ? window.location.origin + '/'
      : window.location.origin + location.pathname + location.search
    window.location.href =
      'https://home.fipai.cn/login?redirect=' + encodeURIComponent(target)
  }, [location])

  return (
    <div className="min-h-screen bg-slate-100 flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-lg p-8 w-full max-w-md text-center">
        <div className="inline-flex mb-4">
          <Logomark size={64} animated glow />
        </div>
        <h1 className="text-2xl font-bold tracking-tight text-ink-900 mb-2">
          Agentic<span className="text-brand-500">Orcha</span>
        </h1>
        <p className="text-slate-500">正在跳转到统一登录...</p>
      </div>
    </div>
  )
}