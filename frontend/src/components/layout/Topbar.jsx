import { useLocation, Link } from 'react-router-dom'
import AvatarMenu from './AvatarMenu'
import { findNavigationItem } from '../../app/navigation'

function Topbar() {
  const location = useLocation()
  const current = findNavigationItem(location.pathname)
  const title = current ? `${current.section.label} / ${current.item.label}` : 'AgenticOrcha'

  return (
    <header className="h-16 bg-white border-b border-slate-200 px-8 flex items-center justify-between shrink-0">
      <div className="flex items-center gap-2 text-sm text-slate-500">
        <i className="fas fa-home" />
        <span>/</span>
        <span className="text-slate-800 font-medium">{title}</span>
      </div>
      <div className="flex items-center gap-4">
        <button className="p-2 rounded-md hover:bg-slate-100 text-slate-500 transition-colors">
          <i className="fas fa-search" />
        </button>
        <Link
          to="/tasks/reviews"
          className="p-2 rounded-md hover:bg-slate-100 text-slate-500 transition-colors relative"
        >
          <i className="fas fa-bell" />
          <span className="absolute -top-1 -right-1 w-4 h-4 bg-primary text-white text-xs font-bold rounded-full flex items-center justify-center">
            3
          </span>
        </Link>
        <AvatarMenu />
      </div>
    </header>
  )
}

export default Topbar
