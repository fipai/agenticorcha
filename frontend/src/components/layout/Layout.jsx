import { Outlet } from 'react-router-dom'
import Sidebar from './Sidebar'
import Topbar from './Topbar'
import { ToastContainer } from '../common/Toast'
import { isEmbedded } from '../../app/embed'

function Layout() {
  // 被 home.fipai.cn 工作台嵌在 iframe 里：菜单在外壳那边，这里只留内容。
  // 也不能锁死高度 —— iframe 内部滚动 + 外壳页面滚动会变成两层滚动条。
  if (isEmbedded()) {
    return (
      <div className="flex min-h-screen">
        <main className="flex-1 p-4 bg-slate-50">
          <Outlet />
        </main>
        <ToastContainer />
      </div>
    )
  }

  return (
    <div className="flex h-screen">
      <Sidebar />
      <div className="flex-1 flex flex-col ml-60 transition-all duration-250">
        <Topbar />
        <main className="flex-1 overflow-y-auto p-6 bg-slate-50">
          <Outlet />
        </main>
      </div>
      <ToastContainer />
    </div>
  )
}

export default Layout
