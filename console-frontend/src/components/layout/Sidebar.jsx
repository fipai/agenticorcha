import { NavLink } from 'react-router-dom'
import clsx from 'clsx'

// Sidebar 配置: 跟老 index.html 的 menuConfig 一致.
// 顶部 4 个 tab (dashboard / builder / runtime / platform) 对应顶层路由,
// 每个 tab 下的二级菜单作为子路由.

const NAV = [
  {
    key: 'dashboard', label: '业务总览', icon: 'fa-th-large', to: '/dashboard',
    children: [
      { to: '/dashboard/overview',  label: '平台指标' },
      { to: '/dashboard/token',     label: 'Token 分析' },
      { to: '/dashboard/analytics', label: '业务分析' },
    ],
  },
  {
    key: 'builder', label: '智能体构建', icon: 'fa-robot', to: '/builder',
    children: [
      { to: '/builder/agents',      label: '智能体列表' },
      { to: '/builder/agents/new',  label: '创建智能体' },
      { to: '/builder/channels',    label: '模型通道' },
      { to: '/builder/models',      label: '模型设置' },
      { to: '/builder/skills',      label: '技能列表' },
      { to: '/builder/tools',       label: '工具集成' },
      { to: '/builder/mcp',         label: 'MCP 设置' },
      { to: '/builder/datasets',    label: '数据集' },
      { to: '/builder/knowledge',   label: '知识库' },
      { to: '/builder/components',  label: '组件库' },
      { to: '/builder/triggers',    label: '触发规则' },
      { to: '/builder/workflows',   label: '流程编排' },
      { to: '/builder/scheduler',   label: '任务调度' },
    ],
  },
  {
    key: 'runtime', label: '执行监控', icon: 'fa-chart-simple', to: '/runtime',
    children: [
      { to: '/runtime/overview',  label: '执行总览' },
      { to: '/runtime/logs',      label: '运行记录' },
      { to: '/runtime/gateway',   label: '路由网关' },
      { to: '/runtime/memory',    label: '记忆管理' },
      { to: '/runtime/optimize',  label: '效果优化' },
      { to: '/runtime/versions',  label: '版本管理' },
    ],
  },
  {
    key: 'platform', label: '平台管理', icon: 'fa-cog', to: '/platform',
    children: [
      { to: '/platform/users',        label: '用户管理' },
      { to: '/platform/tenants',      label: '租户管理' },
      { to: '/platform/permissions',  label: '权限空间' },
      { to: '/platform/audit',        label: '操作日志' },
      { to: '/platform/export',       label: '日志导出' },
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
