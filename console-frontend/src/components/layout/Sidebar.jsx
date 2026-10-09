import { NavLink } from 'react-router-dom'
import clsx from 'clsx'

// Sidebar 配置: 跟老 index.html 的 menuConfig 一致.
// 顶部 4 个 tab (dashboard / builder / runtime / platform) 对应顶层路由,
// 每个 tab 下的二级菜单作为子路由.

const NAV = [
  {
    key: 'tasks', label: '任务中心', icon: 'fa-bullseye', to: '/tasks',
    children: [
      { to: '/tasks', label: '任务看板' },
      { to: '/tasks/list', label: '任务列表' },
      { to: '/tasks/new', label: '创建任务' },
    ],
  },
  {
    key: 'builder', label: '智能体构建', icon: 'fa-robot', to: '/builder',
    children: [
      { to: '/builder/agents',      label: '智能体列表' },
      { to: '/builder/agents/new',  label: '创建智能体' },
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
