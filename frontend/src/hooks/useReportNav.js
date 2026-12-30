import { useEffect } from 'react'
import { useLocation } from 'react-router-dom'
import { postToShell } from '../app/embed'

/**
 * 把 iframe 内的位置上报给外壳（home.fipai.cn 工作台），供它同步菜单高亮。
 * 只在 iframe 里才有意义；不在 iframe 里 postToShell 自己会短路。
 */
export function useReportNav() {
  const location = useLocation()

  useEffect(() => {
    postToShell({ type: 'fip:nav', pathname: location.pathname, search: location.search })
  }, [location.pathname, location.search])
}
