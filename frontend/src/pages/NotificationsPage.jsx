import { useState } from 'react'
import { Loading, Empty, Error } from '../components/common/Loading'
import DemoDataChip from '../components/common/DemoDataChip'
import { useNotifications } from '../hooks/useData'
import { markNotificationRead, markAllNotificationsRead } from '../services/apiService'

function NotificationsPage() {
  const { data: notifications, loading, error, refetch } = useNotifications()
  const [localNotifs, setLocalNotifs] = useState(null)
  const [actionError, setActionError] = useState('')

  const notifs = localNotifs || notifications || []
  const unreadCount = notifs.filter((n) => !n.read).length

  const markAsRead = async (id) => {
    setActionError('')
    const previous = notifs
    setLocalNotifs(notifs.map((n) => (n.id === id ? { ...n, read: true } : n)))
    try {
      await markNotificationRead(id)
    } catch (e) {
      setLocalNotifs(previous)
      setActionError(e.message || '标记已读失败')
    }
  }

  const handleMarkAllRead = async () => {
    setActionError('')
    const previous = notifs
    setLocalNotifs(notifs.map((n) => ({ ...n, read: true })))
    try {
      await markAllNotificationsRead()
    } catch (e) {
      setLocalNotifs(previous)
      setActionError(e.message || '标记全部已读失败')
    }
  }

  if (loading) return <Loading text="加载通知..." />

  if (error) return <Error message={error.message} onRetry={refetch} />

  return (
    <div>
      <div className="flex items-center justify-between mb-4">
        <h2 className="text-xl font-bold">🔔 通知中心</h2>
        <div className="flex items-center gap-3 text-sm">
          {unreadCount > 0 && (
            <button
              onClick={handleMarkAllRead}
              className="text-primary hover:underline"
            >
              标记全部已读
            </button>
          )}
        </div>
      </div>

      {actionError && (
        <div className="mb-3 rounded-lg border border-red-100 bg-red-50 px-3 py-2 text-sm text-red-700">
          {actionError}
        </div>
      )}

      {notifs.length === 0 ? (
        <Empty text="暂无通知" />
      ) : (
        <div className="space-y-3">
          {notifs.map((n) => (
            <div
              key={n.id}
              onClick={() => markAsRead(n.id)}
              className={`flex items-start gap-4 p-4 bg-white border rounded-xl cursor-pointer transition-all ${
                n.read
                  ? 'border-slate-200 opacity-70'
                  : 'border-l-4 border-l-primary hover:shadow-md'
              }`}
            >
              <div className="text-xl" style={{ color: n.color }}>
                <i className={`fas ${n.icon}`} />
              </div>
              <div className="flex-1 min-w-0">
                <div className="font-medium flex items-center gap-2">
                  {n.title}
                  {n.dataSource === 'DEMO' && <DemoDataChip />}
                </div>
                <div className="text-sm text-slate-500 mt-0.5">{n.desc}</div>
              </div>
              <div className="text-xs text-slate-400 whitespace-nowrap">{n.time}</div>
              {!n.read && (
                <span className="w-2 h-2 rounded-full bg-primary shrink-0 mt-2" />
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

export default NotificationsPage
