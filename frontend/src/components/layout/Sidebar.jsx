import { useState } from 'react'
import { NavLink } from 'react-router-dom'
import { cn } from '../../utils/cn'
import { useUserStore } from '../../stores/userStore'
import { Logomark } from '../Logomark'

const menuItems = [
  { path: '/', icon: 'fa-comment-dots', label: '新建对话', exact: true },
  { path: '/sessions', icon: 'fa-clock-rotate-left', label: '历史对话' },
  { divider: true },
  { path: '/agents', icon: 'fa-robot', label: '智能体' },
  { path: '/skills', icon: 'fa-tools', label: '技能' },
  { path: '/resources', icon: 'fa-database', label: '资源' },
  { divider: true },
  { path: '/artifacts', icon: 'fa-file-alt', label: '产出物' },
  { path: '/tasks', icon: 'fa-calendar-check', label: '任务' },
]

function Sidebar() {
  const [collapsed, setCollapsed] = useState(false)
  const { user } = useUserStore()

  const getInitials = (name) => {
    return name ? name.charAt(0).toUpperCase() : 'U'
  }

  return (
    <aside
      className={cn(
        'fixed left-0 top-0 h-screen bg-white border-r border-slate-200 flex flex-col transition-all duration-250 z-50',
        collapsed ? 'w-16' : 'w-60'
      )}
    >
      {/* Logo Area */}
      <div className="h-16 px-5 border-b border-slate-100 flex items-center justify-between shrink-0">
        {!collapsed ? (
          <div className="flex items-center gap-2.5 min-w-0">
            <Logomark size={28} animated />
            <div className="leading-tight min-w-0">
              <div className="font-semibold text-[15px] tracking-tight text-ink-900 truncate">
                Agentic<span className="text-brand-500">Orcha</span>
              </div>
              <div className="mt-0.5 inline-block rounded-full bg-brand-50 text-brand-700 px-2 py-[1px] text-[8px] font-semibold">
                MultiAgent · v1
              </div>
            </div>
          </div>
        ) : (
          <Logomark size={28} animated />
        )}
        <button
          onClick={() => setCollapsed(!collapsed)}
          className="p-1 rounded-md hover:bg-slate-100 text-slate-500 transition-colors"
        >
          <i className="fas fa-bars text-lg" />
        </button>
      </div>

      {/* Menu */}
      <nav className="flex-1 overflow-y-auto py-3 px-2">
        {menuItems.map((item, idx) =>
          item.divider ? (
            <div key={idx} className="border-t border-slate-200 my-2 mx-2" />
          ) : (
            <NavLink
              key={item.path}
              to={item.path}
              end={item.exact}
              className={({ isActive }) =>
                cn(
                  'flex items-center gap-3 px-3 py-2.5 rounded-lg mb-0.5 text-sm transition-colors cursor-pointer',
                  isActive
                    ? 'bg-primary-light text-primary font-medium'
                    : 'text-slate-500 hover:bg-slate-100 hover:text-slate-800'
                )
              }
            >
              <i className={cn('fas', item.icon, 'w-5 text-center shrink-0')} />
              {!collapsed && <span className="truncate">{item.label}</span>}
            </NavLink>
          )
        )}
      </nav>

      {/* User Area */}
      <div className="h-16 px-5 border-t border-slate-100 flex items-center gap-3 shrink-0">
        <div className="w-8 h-8 rounded-full bg-slate-200 flex items-center justify-center text-sm font-semibold text-slate-500 shrink-0">
          {getInitials(user?.name)}
        </div>
        {!collapsed && (
          <div className="overflow-hidden">
            <div className="text-sm font-medium truncate">{user?.name || '用户'}</div>
            <div className="text-xs text-slate-500 truncate">
              {user?.company || ''} {user?.role ? `· ${user.role}` : ''}
            </div>
          </div>
        )}
      </div>
    </aside>
  )
}

export default Sidebar
