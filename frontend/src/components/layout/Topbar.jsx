import { Link, useLocation } from 'react-router-dom'
import AvatarMenu from './AvatarMenu'
import { findNavigationItem } from '../../app/navigation'
import { useNotifications } from '../../hooks/useData'

function Topbar() {
  const location = useLocation()
  const current = findNavigationItem(location.pathname)
  const title = current ? `${current.section.label} / ${current.item.label}` : 'AgenticOrcha'
  const { data: notifications } = useNotifications()
  // 演示数据不计入未读提醒,免得把 seed 通知当成真实待办。
  const unreadCount = (notifications || []).filter((n) => !n.read && n.dataSource !== 'DEMO').length

  return (
    <header className="h-16 bg-white border-b border-slate-200 px-8 flex items-center justify-between shrink-0">
      <div className="flex items-center gap-2 text-sm text-slate-500">
        <i className="fas fa-home" />
        <span>/</span>
        <span className="text-slate-800 font-medium">{title}</span>
      </div>
      <div className="flex items-center gap-4">
        <Link
          to="/notifications"
          className="p-2 rounded-md hover:bg-slate-100 text-slate-500 transition-colors relative"
          title="通知中心"
        >
          <i className="fas fa-bell" />
          {unreadCount > 0 && (
            <span className="absolute -top-1 -right-1 w-4 h-4 bg-primary text-white text-xs font-bold rounded-full flex items-center justify-center">
              {unreadCount > 99 ? '99+' : unreadCount}
            </span>
          )}
        </Link>
        <AvatarMenu />
      </div>
    </header>
  )
}

export default Topbar
