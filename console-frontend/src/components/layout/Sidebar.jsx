import { NavLink } from 'react-router-dom'
import clsx from 'clsx'

// Sidebar 配置: 跟老 index.html 的 menuConfig 一致.
// 顶部 4 个 tab (dashboard / builder / runtime / platform) 对应顶层路由,
// 每个 tab 下的二级菜单作为子路由.
//
// 一级菜单用 end 精确匹配 —— 否则 /builder/agents 会同时点亮 /builder 和
// /builder/agents 两个高亮。

const NAV = [
  {
    key: 'dashboard', label: '概览看板', icon: 'fa-chart-line', to: '/dashboard',
    children: [
      { to: '/dashboard/overview',  label: '运行概览' },
      { to: '/dashboard/token',     label: 'Token 用量' },
      { to: '/dashboard/analytics', label: '业务分析' },
    ],
  },
  {
    key: 'builder', label: '智能体构建', icon: 'fa-robot', to: '/builder',
    children: [
      { to: '/builder/agents',     label: '智能体列表' },
      { to: '/builder/agents/new', label: '创建智能体' },
      { to: '/builder/channels',   label: '渠道管理' },
      { to: '/builder/models',     label: '模型管理' },
      { to: '/builder/skills',     label: '技能管理' },
      { to: '/builder/tools',      label: '工具集成' },
      { to: '/builder/mcp',        label: 'MCP 设置' },
      { to: '/builder/datasets',   label: '数据集' },
      { to: '/builder/knowledge',  label: '知识库' },
      { to: '/builder/components', label: '组件' },
      { to: '/builder/triggers',   label: '触发规则' },
      { to: '/builder/workflows',  label: '工作流' },
      { to: '/builder/scheduler',  label: '调度器' },
    ],
  },
  {
    key: 'runtime', label: '运行时', icon: 'fa-server', to: '/runtime',
    children: [
      { to: '/runtime/overview', label: '运行概览' },
      { to: '/runtime/logs',     label: '运行日志' },
      { to: '/runtime/gateway',  label: '网关通道' },
      { to: '/runtime/memory',   label: '记忆存储' },
      { to: '/runtime/optimize', label: '评测与优化' },
      { to: '/runtime/versions', label: '版本管理' },
    ],
  },
  {
    key: 'platform', label: '平台治理', icon: 'fa-shield-halved', to: '/platform',
    children: [
      { to: '/platform/users',       label: '用户管理' },
      { to: '/platform/tenants',     label: '租户管理' },
      { to: '/platform/permissions', label: '权限矩阵' },
      { to: '/platform/audit',       label: '审计日志' },
      { to: '/platform/export',      label: '审计导出' },
      { to: '/platform/config',      label: '配置中心' },
    ],
  },
]

export default function Sidebar() {
  return (
    <aside className="w-60 bg-white border-r border-slate-200 py-4 px-3 flex-shrink-0 overflow-y-auto">
      {NAV.map((section) => (
        <div key={section.key} className="mb-3">
          <NavLink
            to={section.to}
            end
            className={({ isActive }) =>
              clsx(
                'flex items-center gap-2 px-3 py-1.5 rounded-md text-sm font-medium mb-1',
                isActive
                  ? 'bg-brand-50 text-brand-700'
                  : 'text-slate-500 hover:bg-slate-100 hover:text-slate-800'
              )
            }
          >
            <i className={clsx('fa-solid', section.icon, 'w-4 text-center')} />
            <span>{section.label}</span>
          </NavLink>
          <div className="ml-4 border-l border-slate-100 pl-2 space-y-0.5">
            {section.children.map((c) => (
              <NavLink
                key={c.to}
                to={c.to}
                end
                className={({ isActive }) =>
                  clsx(
                    'block px-3 py-1 rounded text-[13px]',
                    isActive
                      ? 'text-brand-700 font-medium'
                      : 'text-slate-400 hover:text-slate-700'
                  )
                }
              >
                {c.label}
              </NavLink>
            ))}
          </div>
        </div>
      ))}
    </aside>
  )
}
