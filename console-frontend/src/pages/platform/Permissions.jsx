import { useApi } from '../../hooks/useApi'
import { NotConnected } from '../../components/common/NotConnected'

const TITLE = '🔐 权限空间'
const DESC = 'RBAC 角色 × 资源 权限矩阵 — 基于 users.roles + platform_scopes 派生'

const ROLES = [
  { key: 'owner',          label: 'Owner',          color: 'bg-red-50 text-red-700 border-red-100' },
  { key: 'admin',          label: 'Admin',          color: 'bg-amber-50 text-amber-700 border-amber-100' },
  { key: 'developer',      label: 'Developer',      color: 'bg-brand-50 text-brand-700 border-brand-100' },
  { key: 'operator',       label: 'Operator',       color: 'bg-sky-50 text-sky-700 border-sky-100' },
  { key: 'member',         label: 'Member',         color: 'bg-emerald-50 text-emerald-700 border-emerald-100' },
  { key: 'viewer',         label: 'Viewer',         color: 'bg-slate-50 text-slate-500 border-slate-200' },
]

export default function Permissions() {
  const { data, loading, error } = useApi('/api/v1/users?page=1&pageSize=100', [])
  const users = Array.isArray(data) ? data : (data?.items || [])

  const roleCounts = users.reduce((acc, u) => {
    const roles = Array.isArray(u.roles) ? u.roles : []
    roles.forEach(r => { acc[r] = (acc[r] || 0) + 1 })
    return acc
  }, {})

  return (
    <div className="max-w-6xl space-y-4">
      <div>
        <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
        <p className="text-slate-500 text-sm">{DESC}</p>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 p-5">
        <h2 className="text-sm font-semibold text-slate-700 mb-3">角色分布 (基于 users.roles)</h2>
        <div className="grid grid-cols-3 md:grid-cols-6 gap-3">
          {ROLES.map(r => (
            <div key={r.key} className={`px-3 py-3 rounded-lg border ${r.color}`}>
              <div className="text-2xl font-bold">{roleCounts[r.key] || 0}</div>
              <div className="text-xs">{r.label}</div>
            </div>
          ))}
        </div>
        {loading && <div className="text-xs text-slate-400 mt-2">加载用户…</div>}
        {error && <div className="text-xs text-red-600 mt-2">用户列表加载失败:{error}</div>}
        {!loading && !error && users.length === 0 && (
          <div className="text-xs text-slate-400 mt-2">暂无用户数据</div>
        )}
        <div className="text-xs text-slate-400 mt-2">
          当前加载 {users.length} 个用户(单页上限 100)。
        </div>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 p-5">
        <h2 className="text-sm font-semibold text-slate-700 mb-3">资源 × 角色 权限矩阵</h2>
        <NotConnected reason="平台没有运行时权限查询接口 —— 实际生效的权限在 SSO 签发的 JWT 里(platform_roles + product_scopes),服务端按它鉴权,查不到一份可枚举的矩阵。" />
      </div>

      <div className="bg-amber-50 border border-amber-200 rounded-lg px-4 py-3 text-sm text-amber-800">
        <i className="fa-solid fa-circle-info mr-2" />
        平台内 RBAC 编辑走 Account 服务(P2 集成)。上面的角色分布是真实的用户角色统计,
        权限矩阵没有数据源,故显示「未接入」——不要用静态默认策略表冒充实际权限。
      </div>
    </div>
  )
}
