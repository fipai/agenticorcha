import { useEffect, useState } from 'react'
import { api } from '../../services/api'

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

const RESOURCES = [
  { key: 'agents.read',    owner: true, admin: true, developer: true,  operator: true,  member: true,  viewer: true  },
  { key: 'agents.write',   owner: true, admin: true, developer: true,  operator: false, member: false, viewer: false },
  { key: 'agents.delete',  owner: true, admin: true, developer: false, operator: false, member: false, viewer: false },
  { key: 'skills.read',    owner: true, admin: true, developer: true,  operator: true,  member: true,  viewer: true  },
  { key: 'skills.write',   owner: true, admin: true, developer: true,  operator: true,  member: false, viewer: false },
  { key: 'runtime.control',owner: true, admin: true, developer: false, operator: true,  member: false, viewer: false },
  { key: 'users.manage',   owner: true, admin: true, developer: false, operator: false, member: false, viewer: false },
  { key: 'billing.view',   owner: true, admin: true, developer: false, operator: false, member: false, viewer: false },
  { key: 'audit.read',     owner: true, admin: true, developer: false, operator: true,  member: false, viewer: false },
]

function Check({ on }) {
  return on
    ? <i className="fa-solid fa-check text-emerald-600" />
    : <i className="fa-solid fa-xmark text-slate-300" />
}

export default function Permissions() {
  const [users, setUsers] = useState([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    api.get('/api/v1/users?page=1&pageSize=200')
      .then(r => setUsers(Array.isArray(r) ? r : (r?.items || [])))
      .catch(() => {})
      .finally(() => setLoading(false))
  }, [])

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
        {!loading && users.length === 0 && (
          <div className="text-xs text-slate-400 mt-2">暂无用户数据</div>
        )}
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100">
          <h2 className="text-sm font-semibold text-slate-700">资源 × 角色 权限矩阵</h2>
        </div>
        <table className="w-full text-sm">
          <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
            <tr>
              <th className="text-left px-5 py-2 font-medium">resource</th>
              {ROLES.map(r => (
                <th key={r.key} className="text-center px-3 py-2 font-medium">{r.label}</th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {RESOURCES.map(res => (
              <tr key={res.key} className="hover:bg-slate-50">
                <td className="px-5 py-2.5 font-mono text-xs text-slate-700">{res.key}</td>
                {ROLES.map(r => (
                  <td key={r.key} className="px-3 py-2.5 text-center">
                    <Check on={res[r.key]} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="bg-amber-50 border border-amber-200 rounded-lg px-4 py-3 text-sm text-amber-800">
        <i className="fa-solid fa-circle-info mr-2" />
        当前矩阵是静态默认策略;实际生效在 JWT <code>platform_roles</code> + <code>product_scopes</code>(SSO 侧),
        平台内 RBAC 编辑走 Account 服务,见 P2 集成。
      </div>
    </div>
  )
}
